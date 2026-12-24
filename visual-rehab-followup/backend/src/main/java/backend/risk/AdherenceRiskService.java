package backend.risk;

import backend.entity.AlertRecord;
import backend.entity.Patient;
import backend.entity.PatientRiskSnapshot;
import backend.mapper.AlertRecordMapper;
import backend.mapper.PatientMapper;
import backend.mapper.PatientRiskSnapshotMapper;
import backend.service.AlertRuleService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 依从性风险评分编排：快照 → 预警去重 → 生成预警 → RAG 干预建议 → 实时推送。
 *
 * <p>触发点：每日 01:00 扫描（{@code scanAllPatients}）与打卡/量表提交后的实时评估
 * （{@code evaluatePatient}）。风险分日快照 upsert 到 patient_risk_snapshots，
 * 形成可画趋势的风险曲线；预警去重：同患者存在未处理 ADHERENCE_RISK 则跳过，
 * 已处理过的需隔 reAlertDays 且等级升级才再次预警。</p>
 */
@Service
public class AdherenceRiskService {

    private static final Logger log = LoggerFactory.getLogger(AdherenceRiskService.class);

    public static final String RULE_CODE = "ADHERENCE_RISK";
    private static final String RULE_NAME = "依从性风险评分预警";

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private AlertRecordMapper alertRecordMapper;

    @Autowired
    private PatientRiskSnapshotMapper snapshotMapper;

    @Autowired
    private AlertRuleService alertRuleService;

    @Autowired
    private AdherenceRiskScorer scorer;

    @Autowired
    private AlertInterventionService interventionService;

    @Autowired
    private backend.ws.WorkbenchPushService workbenchPushService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 每日扫描：对在管且状态正常的患者评估一次，返回新建预警数
     */
    public int scanAllPatients() {
        Map<String, Object> params = alertRuleService.params(RULE_CODE);
        if (params == null) {
            return 0;
        }
        List<Patient> patients = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                .in(Patient::getFollowupStatus, 1, 2, 3, 4)
                .and(w -> w.isNull(Patient::getStatus).or().in(Patient::getStatus, 0)));
        int created = 0;
        for (Patient p : patients) {
            try {
                if (evaluateAndAlert(p, params) != null) {
                    created++;
                }
            } catch (Exception e) {
                log.warn("患者 {} 风险评分失败：{}", p.getId(), e.getMessage());
            }
        }
        return created;
    }

    /**
     * 打卡/量表提交后的实时评估（不抛异常影响主流程）
     */
    public void evaluatePatient(Long patientId) {
        if (patientId == null) {
            return;
        }
        try {
            Patient patient = patientMapper.selectById(patientId);
            if (patient == null) {
                return;
            }
            Map<String, Object> params = alertRuleService.params(RULE_CODE);
            if (params == null) {
                return;
            }
            evaluateAndAlert(patient, params);
        } catch (Exception e) {
            log.warn("实时依从性风险评估失败 patientId={}：{}", patientId, e.getMessage());
        }
    }

    /**
     * 评估 + 写快照 + 必要时生成预警与干预建议；新生成预警返回非空
     */
    public AlertRecord evaluateAndAlert(Patient patient, Map<String, Object> params) {
        AdherenceRiskScorer.Assessment a = scorer.score(patient, params);
        if (a == null || !a.sufficient) {
            return null;
        }
        upsertSnapshot(patient.getId(), a);
        if (a.level <= 0) {
            return null;
        }

        // 1) 未处理的同类预警已存在 → 不重复
        Long unhandled = alertRecordMapper.selectCount(new LambdaQueryWrapper<AlertRecord>()
                .eq(AlertRecord::getPatientId, patient.getId())
                .eq(AlertRecord::getRuleCode, RULE_CODE)
                .eq(AlertRecord::getHandleStatus, 0));
        if (unhandled != null && unhandled > 0) {
            return null;
        }

        // 2) 近期处理过：reAlertDays 内只有等级升级才再次提醒
        int reAlertDays = intParam(params, "params", "reAlertDays", 7);
        List<AlertRecord> handled = alertRecordMapper.selectList(new LambdaQueryWrapper<AlertRecord>()
                .eq(AlertRecord::getPatientId, patient.getId())
                .eq(AlertRecord::getRuleCode, RULE_CODE)
                .eq(AlertRecord::getHandleStatus, 1)
                .ge(AlertRecord::getHandleTime, LocalDateTime.now().minusDays(reAlertDays))
                .orderByDesc(AlertRecord::getHandleTime)
                .last("LIMIT 1"));
        if (!handled.isEmpty()) {
            Integer lastLevel = handled.get(0).getAlertLevel();
            if (lastLevel != null && lastLevel >= a.level) {
                return null;
            }
        }

        AlertRecord alert = new AlertRecord();
        alert.setAlertType(3);
        alert.setRuleCode(RULE_CODE);
        alert.setPatientId(patient.getId());
        alert.setConsultantId(patient.getCurrentConsultantId());
        alert.setAlertContent(a.summary);
        alert.setEvidenceJson(writeEvidence(a));
        alert.setAlertLevel(a.level);
        alert.setRiskScore(a.score);
        alert.setHandleStatus(0);
        alert.setCreateTime(LocalDateTime.now());
        alertRecordMapper.insert(alert);

        // 3) 生成 RAG 干预建议（失败不影响预警）
        try {
            interventionService.generate(alert, patient, a);
        } catch (Exception e) {
            log.warn("预警 {} 生成干预建议失败：{}", alert.getId(), e.getMessage());
        }
        // 4) 实时推送给责任顾问（三级同时推管理员，逻辑在 PushService）
        try {
            workbenchPushService.pushAlert(alert, patient.getRealName());
        } catch (Exception e) {
            log.warn("预警 {} 推送失败：{}", alert.getId(), e.getMessage());
        }
        return alert;
    }

    private void upsertSnapshot(Long patientId, AdherenceRiskScorer.Assessment a) {
        LocalDate today = LocalDate.now();
        String factorsJson = writeEvidence(a);
        PatientRiskSnapshot exists = snapshotMapper.selectOne(new LambdaQueryWrapper<PatientRiskSnapshot>()
                .eq(PatientRiskSnapshot::getPatientId, patientId)
                .eq(PatientRiskSnapshot::getEvalDate, today)
                .last("LIMIT 1"));
        if (exists == null) {
            PatientRiskSnapshot snap = new PatientRiskSnapshot();
            snap.setPatientId(patientId);
            snap.setScore(a.score);
            snap.setRiskLevel(a.level);
            snap.setFactorsJson(factorsJson);
            snap.setEvalDate(today);
            snap.setCreateTime(LocalDateTime.now());
            snapshotMapper.insert(snap);
        } else {
            PatientRiskSnapshot upd = new PatientRiskSnapshot();
            upd.setId(exists.getId());
            upd.setScore(a.score);
            upd.setRiskLevel(a.level);
            upd.setFactorsJson(factorsJson);
            snapshotMapper.updateById(upd);
        }
    }

    private String writeEvidence(AdherenceRiskScorer.Assessment a) {
        try {
            Map<String, Object> m = new LinkedHashMap<>(scorer.evidence(a));
            Map<String, Object> rule = new LinkedHashMap<>();
            rule.put("code", RULE_CODE);
            rule.put("name", RULE_NAME);
            m.put("rule", rule);
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private static int intParam(Map<String, Object> params, String group, String key, int def) {
        if (params == null) {
            return def;
        }
        Object g = params.get(group);
        if (g instanceof Map<?, ?> gm) {
            Object v = ((Map<String, Object>) gm).get(key);
            if (v instanceof Number n) {
                return n.intValue();
            }
        }
        Object direct = params.get(key);
        if (direct instanceof Number n) {
            return n.intValue();
        }
        return def;
    }
}
