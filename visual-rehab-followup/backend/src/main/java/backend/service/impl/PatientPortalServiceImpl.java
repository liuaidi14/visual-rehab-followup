package backend.service.impl;

import backend.common.UserContext;
import backend.dto.PageResult;
import backend.dto.PortalCheckinRequest;
import backend.dto.PortalFollowupVO;
import backend.dto.PortalOverviewVO;
import backend.dto.PortalPlanVO;
import backend.dto.ScaleRecordVO;
import backend.dto.ScaleVO;
import backend.entity.AlertRecord;
import backend.entity.FollowupPlan;
import backend.entity.FollowupRecord;
import backend.entity.Hospital;
import backend.entity.Patient;
import backend.entity.Scale;
import backend.entity.ScaleRecord;
import backend.entity.User;
import backend.risk.AdherenceRiskService;
import backend.mapper.AlertRecordMapper;
import backend.mapper.FollowupPlanMapper;
import backend.mapper.FollowupRecordMapper;
import backend.mapper.HospitalMapper;
import backend.mapper.PatientMapper;
import backend.mapper.ScaleMapper;
import backend.mapper.ScaleRecordMapper;
import backend.mapper.UserMapper;
import backend.service.PatientPortalService;
import backend.utils.MaskUtil;
import backend.ws.WorkbenchPushService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class PatientPortalServiceImpl implements PatientPortalService {

    /** 患者自报（区别于 1-微信 2-电话 3-现场） */
    private static final int FOLLOWUP_TYPE_SELF = 4;
    private static final int ALERT_ABNORMAL = 3;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 打卡选项文案：落在随访记录摘要里，顾问端与患者端共用同一套说法 */
    private static final Map<Integer, String> TRAINING_LABELS =
            Map.of(1, "按量完成", 2, "完成一部分", 3, "基本没做");
    private static final Map<Integer, String> WEAR_LABELS =
            Map.of(1, "全程按要求", 2, "基本做到", 3, "大部分没做到");
    private static final Map<Integer, String> OUTDOOR_LABELS =
            Map.of(1, "2 小时以上", 2, "1 到 2 小时", 3, "不足 1 小时");

    @Autowired
    private AdherenceRiskService adherenceRiskService;

    @Autowired
    private PatientMapper patientMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private HospitalMapper hospitalMapper;
    @Autowired
    private FollowupRecordMapper followupRecordMapper;
    @Autowired
    private FollowupPlanMapper followupPlanMapper;
    @Autowired
    private ScaleMapper scaleMapper;
    @Autowired
    private ScaleRecordMapper scaleRecordMapper;
    @Autowired
    private AlertRecordMapper alertRecordMapper;
    @Autowired
    private WorkbenchPushService workbenchPushService;

    // ------------------------------------------------------------------ 概览

    @Override
    public PortalOverviewVO overview() {
        Patient patient = currentPatient();

        PortalOverviewVO vo = new PortalOverviewVO();
        vo.setPatientId(patient.getId());
        vo.setRealName(patient.getRealName());
        vo.setPhone(MaskUtil.maskPhone(patient.getPhone()));
        vo.setPrimaryDisease(patient.getPrimaryDisease());
        vo.setSecondaryDisease(patient.getSecondaryDisease());
        vo.setMedicalRecordNo(patient.getMedicalRecordNo());
        vo.setFollowupStatus(patient.getFollowupStatus());
        vo.setComplianceScore(patient.getFollowupCompliance());
        vo.setNextFollowupDate(patient.getNextFollowupDate());
        if (patient.getNextFollowupDate() != null) {
            vo.setDaysToFollowup(ChronoUnit.DAYS.between(LocalDate.now(), patient.getNextFollowupDate()));
        }
        if (patient.getBirthDate() != null) {
            vo.setAge(Period.between(patient.getBirthDate(), LocalDate.now()).getYears());
        }

        User me = loadUser(UserContext.getUserId());
        if (me != null) {
            vo.setGender(me.getGender());
        }
        User consultant = loadUser(patient.getCurrentConsultantId());
        User doctor = loadUser(patient.getCurrentDoctorId());
        if (consultant != null) {
            vo.setConsultantName(displayNameOf(consultant));
            vo.setConsultantPhone(MaskUtil.maskPhone(consultant.getPhone()));
        }
        if (doctor != null) {
            vo.setDoctorName(displayNameOf(doctor));
            vo.setDoctorPhone(MaskUtil.maskPhone(doctor.getPhone()));
        }
        if (patient.getHospitalId() != null) {
            Hospital hospital = hospitalMapper.selectById(patient.getHospitalId());
            if (hospital != null) {
                vo.setHospitalName(hospital.getHospitalName());
            }
        }

        vo.setFollowupCount(Math.toIntExact(followupRecordMapper.selectCount(
                new LambdaQueryWrapper<FollowupRecord>().eq(FollowupRecord::getPatientId, patient.getId()))));

        LambdaQueryWrapper<ScaleRecord> scaleWrapper = new LambdaQueryWrapper<ScaleRecord>()
                .eq(ScaleRecord::getPatientId, patient.getId())
                .orderByDesc(ScaleRecord::getAssessDate);
        List<ScaleRecord> scaleRecords = scaleRecordMapper.selectList(scaleWrapper);
        vo.setScaleCount(scaleRecords.size());
        if (!scaleRecords.isEmpty()) {
            ScaleRecord latest = scaleRecords.get(0);
            vo.setLastScore(latest.getTotalScore());
            vo.setLastLevel(latest.getResultLevel());
            vo.setLastAssessDate(latest.getAssessDate() == null ? null : latest.getAssessDate().toLocalDate());
            Scale scale = scaleMapper.selectById(latest.getScaleId());
            if (scale != null) {
                vo.setLastScaleName(scale.getScaleName());
            }
        }

        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        Long todayCheckins = followupRecordMapper.selectCount(new LambdaQueryWrapper<FollowupRecord>()
                .eq(FollowupRecord::getPatientId, patient.getId())
                .eq(FollowupRecord::getFollowupType, FOLLOWUP_TYPE_SELF)
                .ge(FollowupRecord::getFollowupDate, todayStart));
        vo.setCheckedInToday(todayCheckins != null && todayCheckins > 0);
        return vo;
    }

    // ---------------------------------------------------------------- 随访记录

    @Override
    public PageResult<PortalFollowupVO> myFollowups(Integer pageNum, Integer pageSize) {
        Patient patient = currentPatient();
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);

        PageHelper.startPage(pn, ps);
        List<FollowupRecord> records = followupRecordMapper.selectList(new LambdaQueryWrapper<FollowupRecord>()
                .eq(FollowupRecord::getPatientId, patient.getId())
                .orderByDesc(FollowupRecord::getFollowupDate));
        PageInfo<FollowupRecord> pageInfo = new PageInfo<>(records);

        List<PortalFollowupVO> list = records.stream().map(r -> {
            PortalFollowupVO vo = new PortalFollowupVO();
            vo.setId(r.getId());
            vo.setFollowupDate(r.getFollowupDate());
            vo.setFollowupType(r.getFollowupType());
            vo.setContentSummary(r.getContentSummary());
            vo.setNextFollowupDate(r.getNextFollowupDate());
            vo.setSelfReported(r.getFollowupType() != null && r.getFollowupType() == FOLLOWUP_TYPE_SELF ? 1 : 0);
            User consultant = r.getConsultantId() == null ? null : loadUser(r.getConsultantId());
            vo.setConsultantName(consultant == null ? null : displayNameOf(consultant));
            return vo;
        }).collect(Collectors.toList());

        return PageResult.of(pn, ps, pageInfo.getTotal(), list);
    }

    @Override
    public List<PortalPlanVO> myPlans() {
        Patient patient = currentPatient();
        List<FollowupPlan> plans = followupPlanMapper.selectList(new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getPatientId, patient.getId())
                .in(FollowupPlan::getPlanStatus, 1, 2)
                .orderByAsc(FollowupPlan::getNextFollowupDate));
        if (plans == null || plans.isEmpty()) {
            return Collections.emptyList();
        }
        return plans.stream().map(p -> {
            PortalPlanVO vo = new PortalPlanVO();
            vo.setId(p.getId());
            vo.setNextFollowupDate(p.getNextFollowupDate());
            vo.setFollowupFrequency(p.getFollowupFrequency());
            vo.setPlanStatus(p.getPlanStatus());
            if (p.getNextFollowupDate() != null) {
                vo.setDaysToFollowup(ChronoUnit.DAYS.between(LocalDate.now(), p.getNextFollowupDate()));
            }
            User consultant = p.getConsultantId() == null ? null : loadUser(p.getConsultantId());
            vo.setConsultantName(consultant == null ? null : displayNameOf(consultant));
            return vo;
        }).collect(Collectors.toList());
    }

    // ------------------------------------------------------------------ 量表

    @Override
    public List<ScaleVO> availableScales() {
        List<Scale> scales = scaleMapper.selectList(new LambdaQueryWrapper<Scale>()
                .eq(Scale::getStatus, 1)
                .orderByAsc(Scale::getId));
        return scales.stream().map(s -> {
            ScaleVO vo = new ScaleVO();
            vo.setId(s.getId());
            vo.setScaleName(s.getScaleName());
            vo.setScaleCode(s.getScaleCode());
            vo.setScaleType(s.getScaleType());
            vo.setQuestionJson(s.getQuestionJson());
            vo.setScoreRule(s.getScoreRule());
            vo.setStatus(s.getStatus());
            vo.setCreateTime(s.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }

    @Override
    public PageResult<ScaleRecordVO> myScaleRecords(Integer pageNum, Integer pageSize) {
        Patient patient = currentPatient();
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);

        PageHelper.startPage(pn, ps);
        List<ScaleRecord> records = scaleRecordMapper.selectList(new LambdaQueryWrapper<ScaleRecord>()
                .eq(ScaleRecord::getPatientId, patient.getId())
                .orderByDesc(ScaleRecord::getAssessDate));
        PageInfo<ScaleRecord> pageInfo = new PageInfo<>(records);

        List<ScaleRecordVO> list = records.stream().map(r -> {
            ScaleRecordVO vo = new ScaleRecordVO();
            vo.setId(r.getId());
            vo.setPatientId(r.getPatientId());
            vo.setPatientName(patient.getRealName());
            vo.setScaleId(r.getScaleId());
            vo.setTotalScore(r.getTotalScore());
            vo.setResultLevel(r.getResultLevel());
            vo.setAnswerJson(r.getAnswerJson());
            vo.setAssessDate(r.getAssessDate());
            vo.setCreateTime(r.getCreateTime());
            Scale scale = scaleMapper.selectById(r.getScaleId());
            if (scale != null) {
                vo.setScaleName(scale.getScaleName());
                vo.setScaleType(scale.getScaleType());
            }
            return vo;
        }).collect(Collectors.toList());

        return PageResult.of(pn, ps, pageInfo.getTotal(), list);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long submitScale(Long scaleId, List<Integer> answerScores) {
        Patient patient = currentPatient();
        if (scaleId == null) {
            throw new RuntimeException("请选择量表");
        }
        Scale scale = scaleMapper.selectById(scaleId);
        if (scale == null) {
            throw new RuntimeException("量表不存在");
        }
        if (scale.getStatus() != null && scale.getStatus() == 0) {
            throw new RuntimeException("该量表已停用");
        }
        if (answerScores == null || answerScores.isEmpty()) {
            throw new RuntimeException("请完成全部题目");
        }
        if (answerScores.stream().anyMatch(Objects::isNull)) {
            throw new RuntimeException("还有题目没有作答");
        }
        int questionCount = countQuestions(scale.getQuestionJson());
        if (questionCount > 0 && answerScores.size() != questionCount) {
            throw new RuntimeException("这份量表共 " + questionCount + " 题，请全部作答后再提交");
        }
        if (answerScores.stream().anyMatch(v -> v < 0 || v > 3)) {
            throw new RuntimeException("选项超出范围");
        }
        int total = answerScores.stream().mapToInt(Integer::intValue).sum();
        String level = resolveLevel(scale.getScoreRule(), total);

        ScaleRecord record = new ScaleRecord();
        record.setPatientId(patient.getId());
        record.setScaleId(scale.getId());
        // 患者自评也记在责任顾问名下，方便顾问端按顾问筛得到
        record.setConsultantId(patient.getCurrentConsultantId());
        record.setTotalScore(BigDecimal.valueOf(total));
        record.setResultLevel(level);
        record.setAnswerJson(writeJson(answerScores));
        record.setAssessDate(LocalDateTime.now());
        record.setRemark("患者自评");
        record.setDeleted(0);
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        scaleRecordMapper.insert(record);

        // 重度结果直接提醒顾问：自评是患者主动发出的求救信号，不能只躺在数据库里
        // 分级文案随量表定义走：依从性量表用「依从性差 / 严重不依从」，
        // 只认「重度」会让这条提醒永久失效，所以按「严重 / 差」两个关键词判负向等级
        if (level != null && (level.contains("严重") || level.contains("差"))) {
            String ev = "{\"scaleId\":" + scale.getId() + ",\"totalScore\":" + total
                    + ",\"resultLevel\":\"" + level.replace("\"", "") + "\"}";
            raiseAlert(patient, String.format("患者自评「%s」得分 %d（%s），建议尽快联系",
                    scale.getScaleName(), total, level), 2, "SCALE_NEGATIVE", ev);
        }
        // 量表结果参与依从性风险评分（实时重算并写当日快照）
        adherenceRiskService.evaluatePatient(patient.getId());
        return record.getId();
    }

    // ---------------------------------------------------------------- 每日训练打卡

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String checkin(PortalCheckinRequest request) {
        Patient patient = currentPatient();
        if (request == null || (request.getTraining() == null && request.getWear() == null
                && request.getOutdoor() == null && !StringUtils.hasText(request.getNote()))) {
            throw new RuntimeException("至少填一项再提交");
        }
        checkRange(request.getTraining(), "训练完成情况");
        checkRange(request.getWear(), "遮盖或戴镜时长");
        checkRange(request.getOutdoor(), "户外活动时长");

        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        Long todayCount = followupRecordMapper.selectCount(new LambdaQueryWrapper<FollowupRecord>()
                .eq(FollowupRecord::getPatientId, patient.getId())
                .eq(FollowupRecord::getFollowupType, FOLLOWUP_TYPE_SELF)
                .ge(FollowupRecord::getFollowupDate, todayStart));
        if (todayCount != null && todayCount > 0) {
            throw new RuntimeException("今天已经打过卡了，明天再来记一次");
        }

        // 训练没做、遮盖没到位，都会直接影响疗效，当天就该让顾问知道
        boolean trainingMissed = request.getTraining() != null && request.getTraining() == 3;
        boolean wearMissed = request.getWear() != null && request.getWear() == 3;
        boolean allWorst = trainingMissed && wearMissed
                && request.getOutdoor() != null && request.getOutdoor() == 3;
        boolean abnormal = trainingMissed || wearMissed;

        FollowupRecord record = new FollowupRecord();
        record.setPatientId(patient.getId());
        record.setConsultantId(patient.getCurrentConsultantId() == null ? 0L : patient.getCurrentConsultantId());
        record.setDoctorId(patient.getCurrentDoctorId());
        record.setHospitalId(patient.getHospitalId());
        record.setFollowupType(FOLLOWUP_TYPE_SELF);
        record.setFollowupDate(LocalDateTime.now());
        record.setContentSummary(buildCheckinSummary(request));
        record.setSymptomText(request.getNote());
        record.setComplianceScore(complianceOf(request));
        // 结构化保存三项原值，供依从性风险评分的"训练/遮盖未达标"因子做窗口统计
        record.setTrainingScore(request.getTraining());
        record.setWearScore(request.getWear());
        record.setOutdoorScore(request.getOutdoor());
        record.setIsAbnormal(abnormal ? 1 : 0);
        record.setDeleted(0);
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        followupRecordMapper.insert(record);

        // 打卡是患者自报的真实执行情况，让它参与档案依从性，而不是让这个字段一直停在建档时的手填值
        refreshCompliance(patient);

        if (abnormal) {
            StringBuilder reason = new StringBuilder("患者每日打卡：");
            if (trainingMissed) {
                reason.append("今天基本没做训练");
            }
            if (wearMissed) {
                reason.append(trainingMissed ? "，" : "").append("遮盖或戴镜大部分没做到");
            }
            if (StringUtils.hasText(request.getNote())) {
                reason.append("；").append(request.getNote());
            }
            String ev = "{\"training\":" + request.getTraining() + ",\"wear\":" + request.getWear()
                    + ",\"outdoor\":" + request.getOutdoor() + ",\"allWorst\":" + allWorst
                    + ",\"complianceScore\":" + record.getComplianceScore() + "}";
            raiseAlert(patient, reason.toString(), allWorst ? 3 : 2, "CHECKIN_POOR_DAY", ev);
            // 异常日已即时生成 CHECKIN_POOR_DAY 预警，不再同请求重复触发 ADHERENCE_RISK（每日扫描会统一评估并写快照）
            return "已记录。看到今天的训练没跟上，我们已经同步给你的随访顾问，TA 会联系你一起想办法。";
        }
        adherenceRiskService.evaluatePatient(patient.getId());
        return "已记录，谢谢你的坚持。";
    }

    // ---------------------------------------------------------------- 内部方法

    /** 患者身份唯一来源：token 里的 userId -> patients.user_id */
    private Patient currentPatient() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new RuntimeException("未登录");
        }
        Patient patient = patientMapper.selectOne(new LambdaQueryWrapper<Patient>()
                .eq(Patient::getUserId, userId)
                .last("limit 1"));
        if (patient == null) {
            throw new RuntimeException("当前账号还没有绑定康复档案，请联系你的随访顾问");
        }
        return patient;
    }

    private User loadUser(Long userId) {
        if (userId == null || userId == 0L) {
            return null;
        }
        return userMapper.selectById(userId);
    }

    /** 员工账号里真实姓名大多没填，退回账号名，别让患者看到「待分配」 */
    private String displayNameOf(User user) {
        return StringUtils.hasText(user.getRealName()) ? user.getRealName() : user.getUsername();
    }

    private void checkRange(Integer value, String label) {
        if (value != null && (value < 1 || value > 3)) {
            throw new RuntimeException(label + "取值应为 1-3");
        }
    }

    private String buildCheckinSummary(PortalCheckinRequest request) {
        List<String> parts = new java.util.ArrayList<>();
        // 选项本身是完整短语，标签直接拼读起来更顺（"训练按量完成" 而不是 "训练 按量完成"）
        if (request.getTraining() != null) {
            parts.add("训练" + TRAINING_LABELS.get(request.getTraining()));
        }
        if (request.getWear() != null) {
            parts.add("遮盖戴镜" + WEAR_LABELS.get(request.getWear()));
        }
        if (request.getOutdoor() != null) {
            parts.add("户外 " + OUTDOOR_LABELS.get(request.getOutdoor()));
        }
        StringBuilder sb = new StringBuilder("患者每日打卡：").append(String.join("，", parts));
        if (StringUtils.hasText(request.getNote())) {
            sb.append("。").append(request.getNote());
        }
        return sb.toString();
    }

    /**
     * 依从性评分（1-5，越高越好）：三项统一按 好=5 / 一般=3 / 差=1 折算后取均值。
     * 只对填写项求平均，避免漏填被当成 0 分拉低历史趋势。
     */
    private Integer complianceOf(PortalCheckinRequest request) {
        List<Integer> scores = new java.util.ArrayList<>();
        for (Integer v : new Integer[]{request.getTraining(), request.getWear(), request.getOutdoor()}) {
            if (v != null) {
                scores.add(switch (v) {
                    case 1 -> 5;
                    case 2 -> 3;
                    default -> 1;
                });
            }
        }
        if (scores.isEmpty()) {
            return null;
        }
        return (int) Math.round(scores.stream().mapToInt(Integer::intValue).average().orElse(0));
    }

    /**
     * 按近 7 天打卡均值回写档案依从性。
     * 单日好坏不该直接改写档案评分，用一周窗口既平滑又能反映真实执行情况；没有打卡记录时不动原值。
     */
    private void refreshCompliance(Patient patient) {
        LocalDateTime since = LocalDate.now().minusDays(6).atStartOfDay();
        List<FollowupRecord> recent = followupRecordMapper.selectList(new LambdaQueryWrapper<FollowupRecord>()
                .eq(FollowupRecord::getPatientId, patient.getId())
                .eq(FollowupRecord::getFollowupType, FOLLOWUP_TYPE_SELF)
                .isNotNull(FollowupRecord::getComplianceScore)
                .ge(FollowupRecord::getFollowupDate, since));
        if (recent.isEmpty()) {
            return;
        }
        int avg = (int) Math.round(recent.stream()
                .mapToInt(FollowupRecord::getComplianceScore)
                .average()
                .orElse(0));
        Patient update = new Patient();
        update.setId(patient.getId());
        update.setFollowupCompliance(avg);
        update.setUpdateTime(LocalDateTime.now());
        patientMapper.updateById(update);
        patient.setFollowupCompliance(avg);
    }

    /** 落预警并实时推给责任顾问（危机等级自动加管理员，逻辑在 PushService 里） */
    private void raiseAlert(Patient patient, String content, int level) {
        raiseAlert(patient, content, level, null, null);
    }

    private void raiseAlert(Patient patient, String content, int level, String ruleCode, String evidenceJson) {
        try {
            AlertRecord alert = new AlertRecord();
            alert.setAlertType(ALERT_ABNORMAL);
            alert.setRuleCode(ruleCode);
            alert.setPatientId(patient.getId());
            alert.setConsultantId(patient.getCurrentConsultantId());
            alert.setAlertContent(content);
            alert.setEvidenceJson(evidenceJson);
            alert.setAlertLevel(level);
            alert.setHandleStatus(0);
            alert.setCreateTime(LocalDateTime.now());
            alertRecordMapper.insert(alert);
            workbenchPushService.pushAlert(alert, patient.getRealName());
        } catch (Exception e) {
            log.warn("打卡预警写入失败 patientId={}", patient.getId(), e);
        }
    }

    /** 题目数量，用来挡住「只答两道就提交」这种残缺提交 */
    private int countQuestions(String questionJson) {
        if (!StringUtils.hasText(questionJson)) {
            return 0;
        }
        try {
            JsonNode root = MAPPER.readTree(questionJson);
            return root.isArray() ? root.size() : 0;
        } catch (Exception e) {
            log.warn("题目配置解析失败");
            return 0;
        }
    }

    private String resolveLevel(String scoreRule, int total) {
        if (!StringUtils.hasText(scoreRule)) {
            return null;
        }
        try {
            JsonNode ranges = MAPPER.readTree(scoreRule).get("ranges");
            if (ranges == null || !ranges.isArray()) {
                return null;
            }
            for (JsonNode node : ranges) {
                int min = node.path("min").asInt(0);
                int max = node.path("max").asInt(Integer.MAX_VALUE);
                if (total >= min && total <= max) {
                    return node.path("level").asText(null);
                }
            }
        } catch (Exception e) {
            log.warn("解析分级规则失败: {}", scoreRule);
        }
        return null;
    }

    private String writeJson(List<Integer> scores) {
        try {
            return MAPPER.writeValueAsString(scores);
        } catch (Exception e) {
            throw new RuntimeException("答题结果格式错误");
        }
    }
}
