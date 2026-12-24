package backend.service.impl;

import backend.common.UserContext;
import backend.dto.AlertInterventionVO;
import backend.dto.AlertQueryRequest;
import backend.dto.AlertRecordVO;
import backend.dto.PageResult;
import backend.entity.AlertIntervention;
import backend.entity.AlertRecord;
import backend.entity.FollowupRecord;
import backend.entity.Patient;
import backend.entity.User;
import backend.mapper.AlertInterventionMapper;
import backend.mapper.AlertRecordMapper;
import backend.mapper.FollowupRecordMapper;
import backend.mapper.PatientMapper;
import backend.mapper.UserMapper;
import backend.risk.AdherenceRiskScorer;
import backend.risk.AdherenceRiskService;
import backend.service.AlertRuleService;
import backend.service.AlertService;
import backend.service.OperationLogService;
import backend.service.RegionScopeResolver;
import backend.ws.WorkbenchPushService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AlertServiceImpl extends ServiceImpl<AlertRecordMapper, AlertRecord> implements AlertService {

    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;
    private static final int ROLE_REGION_MANAGER = 5;

    /** 流失预警默认阈值：超过该天数未随访（规则表缺省/未配置时兜底） */
    private static final int LOST_DAYS = 30;
    /** 集中建档默认阈值 */
    private static final int GAP_DAYS = 3;
    private static final int GAP_MIN_COUNT = 5;
    /** 集中结案默认阈值 */
    private static final int CLOSE_DAYS = 3;
    private static final int CLOSE_MIN_COUNT = 5;

    private static final String RULE_LOST = "LOST_30D";
    private static final String RULE_GAP = "CONCENTRATED_GAP";
    private static final String RULE_CLOSE = "CONCENTRATED_CLOSE";

    private static final Set<String> HANDLE_RESULTS = Set.of(
            "CONTACTED", "PLAN_ADJUSTED", "REVISIT_BOOKED", "CLOSED");

    private static final Map<String, String> HANDLE_RESULT_NAMES = Map.of(
            "CONTACTED", "已电话联系",
            "PLAN_ADJUSTED", "已调整训练方案",
            "REVISIT_BOOKED", "已预约复查",
            "CLOSED", "无需处理/已结案");

    private static final Map<String, String> FALLBACK_RULE_NAMES = Map.of(
            "ADHERENCE_RISK", "依从性风险评分预警",
            "CHECKIN_POOR_DAY", "当日训练/遮盖未达标",
            "SCALE_NEGATIVE", "量表自评负向",
            "CRISIS_GUARD", "AI 危机信号");

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private backend.ws.WorkbenchPushService workbenchPushService;

    @Autowired
    private RegionScopeResolver regionScopeResolver;

    @Autowired
    private AlertRuleService alertRuleService;

    @Autowired
    private AdherenceRiskService adherenceRiskService;

    @Autowired
    private AlertInterventionMapper interventionMapper;

    @Autowired
    private FollowupRecordMapper followupRecordMapper;

    @Autowired
    private OperationLogService operationLogService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    // ==================== 查询与处理 ====================

    @Override
    public PageResult<AlertRecordVO> pageQuery(AlertQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<AlertRecord> wrapper = new LambdaQueryWrapper<>();
        applyScope(wrapper);

        if (request.getAlertType() != null) {
            wrapper.eq(AlertRecord::getAlertType, request.getAlertType());
        }
        if (request.getAlertLevel() != null) {
            wrapper.eq(AlertRecord::getAlertLevel, request.getAlertLevel());
        }
        if (request.getHandleStatus() != null) {
            wrapper.eq(AlertRecord::getHandleStatus, request.getHandleStatus());
        }
        if (request.getStartDate() != null) {
            wrapper.ge(AlertRecord::getCreateTime, request.getStartDate().atStartOfDay());
        }
        if (request.getEndDate() != null) {
            wrapper.lt(AlertRecord::getCreateTime, request.getEndDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByAsc(AlertRecord::getHandleStatus)
                .orderByDesc(AlertRecord::getAlertLevel)
                .orderByDesc(AlertRecord::getCreateTime);

        PageHelper.startPage(pageNum, pageSize);
        List<AlertRecord> list = list(wrapper);
        PageInfo<AlertRecord> pageInfo = new PageInfo<>(list);

        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(list));
    }

    @Override
    public void handle(Long id, String handleRemark) {
        handle(id, handleRemark, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handle(Long id, String handleRemark, String handleResult) {
        AlertRecord alert = getById(id);
        if (alert == null) {
            throw new RuntimeException("预警记录不存在");
        }
        if (alert.getHandleStatus() != null && alert.getHandleStatus() == 1) {
            throw new RuntimeException("该预警已处理");
        }
        String result = null;
        if (StringUtils.hasText(handleResult)) {
            result = handleResult.trim().toUpperCase();
            if (!HANDLE_RESULTS.contains(result)) {
                throw new RuntimeException("处置结果不合法（CONTACTED / PLAN_ADJUSTED / REVISIT_BOOKED / CLOSED）");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        AlertRecord update = new AlertRecord();
        update.setId(id);
        update.setHandleStatus(1);
        update.setHandleUserId(UserContext.getUserId());
        update.setHandleTime(now);
        update.setHandleRemark(handleRemark);
        update.setHandleResult(result);
        updateById(update);

        // 处置留痕：写操作日志（之前只有 remark 落库，审计里看不到谁在什么时候怎么处置）
        String resultName = result == null ? "" : "，结果：" + HANDLE_RESULT_NAMES.getOrDefault(result, result);
        operationLogService.record("预警中心", "处理预警", id,
                "处理预警 #" + id + "（患者 " + alert.getPatientId() + "）" + resultName
                        + (StringUtils.hasText(handleRemark) ? "，说明：" + handleRemark : ""));
    }

    @Override
    public Long unhandledCount() {
        LambdaQueryWrapper<AlertRecord> wrapper = new LambdaQueryWrapper<>();
        applyScope(wrapper);
        wrapper.eq(AlertRecord::getHandleStatus, 0);
        return count(wrapper);
    }

    // ==================== 扫描任务 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> scanAll() {
        int lostCount = scanLostPatients();
        int gapCount = scanConcentratedGap();
        int closeCount = scanConcentratedClose();
        int riskCount = adherenceRiskService.scanAllPatients();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lostAlertCount", lostCount);
        result.put("gapAlertCount", gapCount);
        result.put("closeAlertCount", closeCount);
        result.put("adherenceRiskCount", riskCount);
        result.put("generated", lostCount + gapCount + closeCount + riskCount);
        result.put("scanTime", LocalDateTime.now().toString());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int scanLostPatients() {
        Map<String, Object> rule = alertRuleService.params(RULE_LOST);
        if (rule == null) {
            return 0;
        }
        int days = intOr(rule, "days", LOST_DAYS);
        int level3Days = intOr(rule, "level3Days", 60);
        LocalDate threshold = LocalDate.now().minusDays(days);

        // 候选：未流失、未结案的患者
        List<Patient> candidates = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                .in(Patient::getFollowupStatus, 1, 2, 3, 4)
                .and(w -> w.isNull(Patient::getStatus).or().in(Patient::getStatus, 0, 1)));

        if (candidates.isEmpty()) {
            return 0;
        }

        // 已存在未处理流失预警的患者，避免重复
        Set<Long> alertedPatientIds = alertRecordMapper()
                .selectList(new LambdaQueryWrapper<AlertRecord>()
                        .eq(AlertRecord::getAlertType, 1)
                        .eq(AlertRecord::getHandleStatus, 0))
                .stream().map(AlertRecord::getPatientId).filter(Objects::nonNull).collect(Collectors.toSet());

        int count = 0;
        for (Patient patient : candidates) {
            LocalDate baseDate = patient.getNextFollowupDate();
            if (baseDate == null && patient.getCreateTime() != null) {
                baseDate = patient.getCreateTime().toLocalDate();
            }
            if (baseDate == null || !baseDate.isBefore(threshold)) {
                continue;
            }
            if (alertedPatientIds.contains(patient.getId())) {
                continue;
            }

            long overdueDays = ChronoUnit.DAYS.between(baseDate, LocalDate.now());

            AlertRecord alert = new AlertRecord();
            alert.setAlertType(1);
            alert.setRuleCode(RULE_LOST);
            alert.setPatientId(patient.getId());
            alert.setConsultantId(patient.getCurrentConsultantId());
            alert.setAlertContent(String.format("患者【%s】已 %d 天未随访（应随访日期：%s），存在流失风险",
                    patient.getRealName() == null ? "未知" : patient.getRealName(), overdueDays, baseDate));
            alert.setEvidenceJson(String.format("{\"baseDate\":\"%s\",\"overdueDays\":%d,\"thresholdDays\":%d,\"rule\":\"%s\"}",
                    baseDate, overdueDays, days, RULE_LOST));
            alert.setAlertLevel(overdueDays >= level3Days ? 3 : 2);
            alert.setHandleStatus(0);
            alert.setCreateTime(LocalDateTime.now());
            save(alert);

            // 实时推给责任顾问（等级 3 时同时推管理员）
            workbenchPushService.pushAlert(alert, patient.getRealName());

            // 联动患者状态：标记流失预警
            Patient upd = new Patient();
            upd.setId(patient.getId());
            upd.setStatus(1);
            upd.setFollowupStatus(4);
            upd.setUpdateTime(LocalDateTime.now());
            patientMapper.updateById(upd);

            alertedPatientIds.add(patient.getId());
            count++;
        }
        log.info("【流失预警】本轮生成 {} 条", count);
        return count;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int scanConcentratedGap() {
        Map<String, Object> rule = alertRuleService.params(RULE_GAP);
        if (rule == null) {
            return 0;
        }
        int gapDays = Math.max(1, intOr(rule, "days", GAP_DAYS));
        int minCount = Math.max(1, intOr(rule, "minCount", GAP_MIN_COUNT));

        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(gapDays - 1L);

        List<Patient> recent = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                .select(Patient::getId, Patient::getCurrentConsultantId, Patient::getCreateTime)
                .isNotNull(Patient::getCurrentConsultantId)
                .ge(Patient::getCreateTime, start.atStartOfDay())
                .lt(Patient::getCreateTime, end.plusDays(1).atStartOfDay()));

        if (recent.isEmpty()) {
            return 0;
        }

        Map<Long, Map<LocalDate, Long>> agg = recent.stream()
                .filter(p -> p.getCreateTime() != null)
                .collect(Collectors.groupingBy(Patient::getCurrentConsultantId,
                        Collectors.groupingBy(p -> p.getCreateTime().toLocalDate(), Collectors.counting())));

        Set<Long> alertedConsultants = alertRecordMapper()
                .selectList(new LambdaQueryWrapper<AlertRecord>()
                        .eq(AlertRecord::getAlertType, 2)
                        .eq(AlertRecord::getHandleStatus, 0))
                .stream().map(AlertRecord::getConsultantId).filter(Objects::nonNull).collect(Collectors.toSet());

        int count = 0;
        for (Map.Entry<Long, Map<LocalDate, Long>> entry : agg.entrySet()) {
            Long consultantId = entry.getKey();
            Map<LocalDate, Long> daily = entry.getValue();
            if (alertedConsultants.contains(consultantId)) {
                continue;
            }
            boolean continuous = true;
            for (int i = 0; i < gapDays; i++) {
                Long dailyCount = daily.getOrDefault(start.plusDays(i), 0L);
                if (dailyCount < minCount) {
                    continuous = false;
                    break;
                }
            }
            if (!continuous) {
                continue;
            }

            String consultantName = getInChargeName(consultantId);
            AlertRecord alert = new AlertRecord();
            alert.setAlertType(2);
            alert.setRuleCode(RULE_GAP);
            alert.setConsultantId(consultantId);
            alert.setAlertContent(String.format("顾问【%s】连续 %d 天每日建档 ≥%d 人，疑似集中刷量或空档补录",
                    consultantName, gapDays, minCount));
            alert.setEvidenceJson(String.format("{\"days\":%d,\"minCount\":%d,\"from\":\"%s\",\"to\":\"%s\"}",
                    gapDays, minCount, start, end));
            alert.setAlertLevel(2);
            alert.setHandleStatus(0);
            alert.setCreateTime(LocalDateTime.now());
            save(alert);

            // 这条是审计顾问的，只推管理员
            workbenchPushService.pushAlert(alert, null);

            alertedConsultants.add(consultantId);
            count++;
        }
        log.info("【集中空档预警】本轮生成 {} 条", count);
        return count;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int scanConcentratedClose() {
        Map<String, Object> rule = alertRuleService.params(RULE_CLOSE);
        if (rule == null) {
            return 0;
        }
        int closeDays = Math.max(1, intOr(rule, "days", CLOSE_DAYS));
        int minCount = Math.max(1, intOr(rule, "minCount", CLOSE_MIN_COUNT));

        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(closeDays - 1L);

        List<Patient> closed = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                .select(Patient::getId, Patient::getCurrentConsultantId, Patient::getClosedAt)
                .isNotNull(Patient::getCurrentConsultantId)
                .isNotNull(Patient::getClosedAt)
                .ge(Patient::getClosedAt, start.atStartOfDay())
                .lt(Patient::getClosedAt, end.plusDays(1).atStartOfDay()));

        if (closed.isEmpty()) {
            return 0;
        }

        Map<Long, Map<LocalDate, Long>> agg = closed.stream()
                .collect(Collectors.groupingBy(Patient::getCurrentConsultantId,
                        Collectors.groupingBy(p -> p.getClosedAt().toLocalDate(), Collectors.counting())));

        Set<Long> alerted = alertRecordMapper()
                .selectList(new LambdaQueryWrapper<AlertRecord>()
                        .eq(AlertRecord::getAlertType, 4)
                        .eq(AlertRecord::getHandleStatus, 0))
                .stream().map(AlertRecord::getConsultantId).filter(Objects::nonNull).collect(Collectors.toSet());

        int count = 0;
        for (Map.Entry<Long, Map<LocalDate, Long>> entry : agg.entrySet()) {
            Long consultantId = entry.getKey();
            if (consultantId == null || alerted.contains(consultantId)) {
                continue;
            }
            Map<LocalDate, Long> daily = entry.getValue();
            boolean continuous = true;
            long total = 0;
            for (int i = 0; i < closeDays; i++) {
                long dailyCount = daily.getOrDefault(start.plusDays(i), 0L);
                total += dailyCount;
                if (dailyCount < minCount) {
                    continuous = false;
                    break;
                }
            }
            if (!continuous) {
                continue;
            }

            AlertRecord alert = new AlertRecord();
            alert.setAlertType(4);
            alert.setRuleCode(RULE_CLOSE);
            alert.setConsultantId(consultantId);
            alert.setAlertContent(String.format("顾问【%s】连续 %d 天每日结案 ≥%d 人（共 %d 人），疑似集中结案转移患者，请核查",
                    getInChargeName(consultantId), closeDays, minCount, total));
            alert.setEvidenceJson(String.format("{\"days\":%d,\"minCount\":%d,\"total\":%d,\"from\":\"%s\",\"to\":\"%s\"}",
                    closeDays, minCount, total, start, end));
            alert.setAlertLevel(3);
            alert.setHandleStatus(0);
            alert.setCreateTime(LocalDateTime.now());
            save(alert);
            workbenchPushService.pushAlert(alert, null);

            alerted.add(consultantId);
            count++;
        }
        log.info("【集中结案预警】本轮生成 {} 条", count);
        return count;
    }

    // ==================== 干预效果统计 ====================

    @Override
    public Map<String, Object> effectStats() {
        int windowDays = 30;
        LocalDateTime since = LocalDateTime.now().minusDays(windowDays);
        List<AlertRecord> alerts = list(new LambdaQueryWrapper<AlertRecord>()
                .ge(AlertRecord::getCreateTime, since));

        autoFillRuleCode(alerts);

        List<Long> patientIds = alerts.stream().map(AlertRecord::getPatientId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, List<FollowupRecord>> recordsByPatient = loadCheckins(patientIds, since.minusDays(windowDays));

        Stats handled = new Stats();
        Stats unhandled = new Stats();
        Map<String, Stats> byRule = new LinkedHashMap<>();
        Map<Integer, Stats> byLevel = new LinkedHashMap<>();
        Map<String, String> ruleNames = ruleNameMap();

        for (AlertRecord a : alerts) {
            boolean isHandled = a.getHandleStatus() != null && a.getHandleStatus() == 1 && a.getHandleTime() != null;
            LocalDateTime anchor = isHandled ? a.getHandleTime() : a.getCreateTime();
            if (anchor == null) {
                continue;
            }
            PrePost pp = prePost(recordsByPatient.get(a.getPatientId()), anchor);
            boolean evaluable = pp.postCount >= 3;
            Double delta = evaluable && pp.preCount > 0 ? pp.postMean - pp.preMean : null;

            Stats s = isHandled ? handled : unhandled;
            s.total++;
            if (evaluable) {
                s.evaluable++;
                s.sumPost += pp.postMean;
                if (delta != null) {
                    s.sumDelta += delta;
                    s.deltaN++;
                    if (delta > 0) {
                        s.rise++;
                    }
                }
            }
            if (isHandled) {
                String code = a.getRuleCode() == null ? "OTHER" : a.getRuleCode();
                Stats rs = byRule.computeIfAbsent(code, k -> new Stats());
                rs.total++;
                if (evaluable) {
                    rs.evaluable++;
                    rs.sumPost += pp.postMean;
                    if (delta != null) {
                        rs.sumDelta += delta;
                        rs.deltaN++;
                        if (delta > 0) {
                            rs.rise++;
                        }
                    }
                }
            }
            if (evaluable && a.getAlertLevel() != null && a.getAlertLevel() >= 1 && a.getAlertLevel() <= 3) {
                Stats ls = byLevel.computeIfAbsent(a.getAlertLevel(), k -> new Stats());
                ls.total++;
                ls.evaluable++;
                ls.sumPost += pp.postMean;
                if (delta != null) {
                    ls.sumDelta += delta;
                    ls.deltaN++;
                    if (delta > 0) {
                        ls.rise++;
                    }
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("windowDays", windowDays);
        out.put("handled", handled.toMap());
        out.put("unhandled", unhandled.toMap());
        Map<String, Object> compare = new LinkedHashMap<>();
        compare.put("handled", handled.toMap());
        compare.put("unhandled", unhandled.toMap());
        out.put("groupCompare", compare);

        List<Map<String, Object>> ruleList = new ArrayList<>();
        for (Map.Entry<String, Stats> e : byRule.entrySet()) {
            Map<String, Object> m = e.getValue().toMap();
            m.put("ruleCode", e.getKey());
            m.put("ruleName", ruleNames.getOrDefault(e.getKey(), e.getKey()));
            ruleList.add(m);
        }
        out.put("byRule", ruleList);

        List<Map<String, Object>> levelList = new ArrayList<>();
        for (int lv = 1; lv <= 3; lv++) {
            Stats s = byLevel.getOrDefault(lv, new Stats());
            Map<String, Object> m = s.toMap();
            m.put("alertLevel", lv);
            levelList.add(m);
        }
        out.put("levelMonotonic", levelList);
        return out;
    }

    private static class Stats {
        int total;
        int evaluable;
        double sumPost;
        double sumDelta;
        int deltaN;
        int rise;

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("total", total);
            m.put("evaluable", evaluable);
            m.put("avgPostCompliance", evaluable == 0 ? null : round1(sumPost / evaluable));
            m.put("avgDelta", deltaN == 0 ? null : round1(sumDelta / deltaN));
            m.put("riseRate", deltaN == 0 ? null : round3(rise * 1.0 / deltaN));
            return m;
        }
    }

    private record PrePost(double preMean, int preCount, double postMean, int postCount) {
    }

    private PrePost prePost(List<FollowupRecord> records, LocalDateTime anchor) {
        if (records == null || records.isEmpty()) {
            return new PrePost(0, 0, 0, 0);
        }
        double preSum = 0;
        int preN = 0;
        double postSum = 0;
        int postN = 0;
        LocalDateTime preStart = anchor.minusDays(7);
        LocalDateTime postEnd = anchor.plusDays(7);
        for (FollowupRecord r : records) {
            if (r.getFollowupDate() == null || r.getComplianceScore() == null) {
                continue;
            }
            LocalDateTime d = r.getFollowupDate();
            if (!d.isBefore(preStart) && d.isBefore(anchor)) {
                preSum += r.getComplianceScore();
                preN++;
            } else if (d.isAfter(anchor) && !d.isAfter(postEnd)) {
                postSum += r.getComplianceScore();
                postN++;
            }
        }
        return new PrePost(preN == 0 ? 0 : preSum / preN, preN, postN == 0 ? 0 : postSum / postN, postN);
    }

    private Map<Long, List<FollowupRecord>> loadCheckins(List<Long> patientIds, LocalDateTime since) {
        if (patientIds == null || patientIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<FollowupRecord> records = followupRecordMapper.selectList(new LambdaQueryWrapper<FollowupRecord>()
                .in(FollowupRecord::getPatientId, patientIds)
                .eq(FollowupRecord::getFollowupType, 4)
                .isNotNull(FollowupRecord::getComplianceScore)
                .ge(FollowupRecord::getFollowupDate, since));
        return records.stream().collect(Collectors.groupingBy(FollowupRecord::getPatientId));
    }

    // ==================== 私有方法 ====================

    private void autoFillRuleCode(List<AlertRecord> alerts) {
        for (AlertRecord a : alerts) {
            if (a.getRuleCode() != null && !a.getRuleCode().isBlank()) {
                continue;
            }
            if (a.getAlertType() == null) {
                continue;
            }
            a.setRuleCode(switch (a.getAlertType()) {
                case 1 -> RULE_LOST;
                case 2 -> RULE_GAP;
                case 4 -> RULE_CLOSE;
                default -> null;
            });
        }
    }

    private Map<String, String> ruleNameMap() {
        Map<String, String> map = new HashMap<>(FALLBACK_RULE_NAMES);
        map.putAll(alertRuleService.ruleNames());
        return map;
    }

    private AlertRecordMapper alertRecordMapper() {
        return baseMapper;
    }

    private void applyScope(LambdaQueryWrapper<AlertRecord> wrapper) {
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role == null) {
            wrapper.eq(AlertRecord::getId, -1L);
        } else if (role == ROLE_DOCTOR) {
            wrapper.eq(AlertRecord::getConsultantId, currentUserId);
        } else if (role == ROLE_CONSULTANT) {
            wrapper.eq(AlertRecord::getConsultantId, currentUserId);
        } else if (role == ROLE_REGION_MANAGER) {
            // 区域经理：本区域患者相关预警（含集中结案这类 patient_id 为空的预警，退到责任顾问的区域判断）
            List<Long> patientIds = regionScopeResolver.patientIds();
            List<Long> consultantIds = regionScopeResolver.consultantIds();
            if (patientIds.isEmpty() && consultantIds.isEmpty()) {
                wrapper.eq(AlertRecord::getId, -1L);
            } else {
                wrapper.and(w -> {
                    boolean hasPatient = !patientIds.isEmpty();
                    if (hasPatient) {
                        w.in(AlertRecord::getPatientId, patientIds);
                    }
                    if (!consultantIds.isEmpty()) {
                        if (hasPatient) {
                            w.or();
                        }
                        w.in(AlertRecord::getConsultantId, consultantIds);
                    }
                });
            }
        }
        // 管理员不加限制
    }

    private String getInChargeName(Long userId) {
        if (userId == null) {
            return "未知";
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            return "未知";
        }
        return user.getRealName() != null ? user.getRealName() : user.getUsername();
    }

    private List<AlertRecordVO> toVOList(List<AlertRecord> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> patientIds = list.stream().map(AlertRecord::getPatientId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Patient> patientMap = patientIds.isEmpty() ? Collections.emptyMap()
                : patientMapper.selectBatchIds(patientIds).stream()
                .collect(Collectors.toMap(Patient::getId, p -> p, (a, b) -> a));

        List<Long> userIds = list.stream()
                .flatMap(a -> java.util.stream.Stream.of(a.getConsultantId(), a.getHandleUserId()))
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, User> userMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        // 规则名
        Map<String, String> ruleNames = ruleNameMap();

        // 干预建议批量查询
        List<Long> alertIds = list.stream().map(AlertRecord::getId).filter(Objects::nonNull).collect(Collectors.toList());
        Map<Long, AlertIntervention> interventionMap = new HashMap<>();
        if (!alertIds.isEmpty()) {
            List<AlertIntervention> its = interventionMapper.selectList(new LambdaQueryWrapper<AlertIntervention>()
                    .in(AlertIntervention::getAlertId, alertIds)
                    .orderByAsc(AlertIntervention::getId));
            for (AlertIntervention it : its) {
                interventionMap.putIfAbsent(it.getAlertId(), it);
            }
        }

        // 已处理预警的"处置后 7 天依从性"批量算
        Map<Long, int[]> changes = complianceChanges(list);

        return list.stream().map(a -> {
            AlertRecordVO vo = new AlertRecordVO();
            vo.setId(a.getId());
            vo.setAlertType(a.getAlertType());
            vo.setRuleCode(a.getRuleCode());
            vo.setRuleName(a.getRuleCode() == null ? null : ruleNames.getOrDefault(a.getRuleCode(), a.getRuleCode()));
            vo.setPatientId(a.getPatientId());
            Patient patient = patientMap.get(a.getPatientId());
            if (patient != null) {
                vo.setPatientName(patient.getRealName());
            }
            vo.setConsultantId(a.getConsultantId());
            vo.setConsultantName(displayName(userMap.get(a.getConsultantId())));
            vo.setAlertContent(a.getAlertContent());
            vo.setEvidence(parseEvidence(a.getEvidenceJson()));
            vo.setAlertLevel(a.getAlertLevel());
            vo.setRiskScore(a.getRiskScore());
            vo.setHandleStatus(a.getHandleStatus());
            vo.setHandleUserId(a.getHandleUserId());
            vo.setHandleUserName(displayName(userMap.get(a.getHandleUserId())));
            vo.setHandleTime(a.getHandleTime());
            vo.setHandleRemark(a.getHandleRemark());
            vo.setHandleResult(a.getHandleResult());
            vo.setHandleResultName(a.getHandleResult() == null ? null
                    : HANDLE_RESULT_NAMES.getOrDefault(a.getHandleResult(), a.getHandleResult()));
            AlertIntervention it = interventionMap.get(a.getId());
            if (it != null) {
                vo.setIntervention(toInterventionVO(it));
            }
            int[] chg = changes.get(a.getId());
            if (chg != null) {
                vo.setAfterCompliance(chg[0]);
                if (chg[1] != Integer.MIN_VALUE) {
                    vo.setComplianceDelta(chg[1]);
                }
            }
            vo.setCreateTime(a.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }

    /**
     * 批量计算已处理预警的处置后 7 天依从性均值与变化；不足 3 条打卡不返回
     *
     * @return alertId → [afterCompliance, delta]（delta 无前值时用 Integer.MIN_VALUE 占位）
     */
    private Map<Long, int[]> complianceChanges(List<AlertRecord> alerts) {
        List<AlertRecord> handled = alerts.stream()
                .filter(a -> a.getHandleStatus() != null && a.getHandleStatus() == 1 && a.getHandleTime() != null)
                .collect(Collectors.toList());
        if (handled.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> pids = handled.stream().map(AlertRecord::getPatientId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        LocalDateTime minAnchor = handled.stream().map(AlertRecord::getHandleTime)
                .min(LocalDateTime::compareTo).orElse(LocalDateTime.now());
        LocalDateTime maxAnchor = handled.stream().map(AlertRecord::getHandleTime)
                .max(LocalDateTime::compareTo).orElse(LocalDateTime.now());
        Map<Long, List<FollowupRecord>> recs = loadCheckins(pids, minAnchor.minusDays(8));
        Map<Long, int[]> out = new HashMap<>();
        for (AlertRecord a : handled) {
            if (a.getHandleTime().isAfter(maxAnchor)) {
                continue;
            }
            PrePost pp = prePost(recs.get(a.getPatientId()), a.getHandleTime());
            if (pp.postCount < 3) {
                continue;
            }
            int after = (int) Math.round(pp.postMean);
            int delta = pp.preCount > 0 ? after - (int) Math.round(pp.preMean) : Integer.MIN_VALUE;
            out.put(a.getId(), new int[]{after, delta});
        }
        return out;
    }

    private AlertInterventionVO toInterventionVO(AlertIntervention it) {
        AlertInterventionVO vo = new AlertInterventionVO();
        vo.setId(it.getId());
        vo.setAlertId(it.getAlertId());
        vo.setQueryText(it.getQueryText());
        vo.setSuggestion(it.getSuggestion());
        vo.setSource(it.getSource());
        vo.setCreateTime(it.getCreateTime());
        if (StringUtils.hasText(it.getRefsJson())) {
            try {
                List<Map<String, Object>> refs = objectMapper.readValue(it.getRefsJson(),
                        new TypeReference<List<Map<String, Object>>>() {
                        });
                for (Map<String, Object> r : refs) {
                    AlertInterventionVO.Ref ref = new AlertInterventionVO.Ref();
                    Object cid = r.get("chunkId");
                    if (cid instanceof Number n) {
                        ref.setChunkId(n.longValue());
                    } else if (cid != null) {
                        try {
                            ref.setChunkId(Long.parseLong(String.valueOf(cid)));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    ref.setCode(r.get("code") == null ? null : String.valueOf(r.get("code")));
                    ref.setTitle(r.get("title") == null ? null : String.valueOf(r.get("title")));
                    Object sc = r.get("score");
                    if (sc instanceof Number n) {
                        ref.setScore(n.doubleValue());
                    }
                    vo.getRefs().add(ref);
                }
            } catch (Exception ignored) {
            }
        }
        return vo;
    }

    private Map<String, Object> parseEvidence(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            Map<String, Object> raw = new LinkedHashMap<>();
            raw.put("raw", json);
            return raw;
        }
    }

    private String displayName(User user) {
        if (user == null) {
            return null;
        }
        return user.getRealName() != null ? user.getRealName() : user.getUsername();
    }

    private static int intOr(Map<String, Object> map, String key, int def) {
        if (map == null) {
            return def;
        }
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v != null) {
            try {
                return (int) Double.parseDouble(String.valueOf(v));
            } catch (NumberFormatException ignored) {
            }
        }
        return def;
    }

    private static double round1(double v) {
        return Math.round(v * 10d) / 10d;
    }

    private static double round3(double v) {
        return Math.round(v * 1000d) / 1000d;
    }
}
