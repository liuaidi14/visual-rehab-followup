package backend.service.impl;

import backend.common.BizException;
import backend.common.UserContext;
import backend.dto.PageResult;
import backend.dto.ScaleRecordSaveRequest;
import backend.dto.ScaleRecordVO;
import backend.dto.ScaleSaveRequest;
import backend.dto.ScaleTrendPointVO;
import backend.dto.ScaleVO;
import backend.entity.Patient;
import backend.service.RegionScopeResolver;
import backend.entity.Scale;
import backend.entity.ScaleRecord;
import backend.entity.User;
import backend.mapper.PatientMapper;
import backend.mapper.ScaleMapper;
import backend.mapper.ScaleRecordMapper;
import backend.mapper.UserMapper;
import backend.service.ScaleService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ScaleServiceImpl extends ServiceImpl<ScaleMapper, Scale> implements ScaleService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final int ROLE_PATIENT = 1;
    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;
    private static final int ROLE_REGION_MANAGER = 5;

    @Autowired
    private ScaleRecordMapper scaleRecordMapper;

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private RegionScopeResolver regionScopeResolver;

    @Autowired
    private UserMapper userMapper;

    // ==================== 量表定义 ====================

    @Override
    public List<ScaleVO> listScales(Integer scaleType, Boolean onlyEnabled) {
        LambdaQueryWrapper<Scale> wrapper = new LambdaQueryWrapper<>();
        if (scaleType != null) {
            wrapper.eq(Scale::getScaleType, scaleType);
        }
        if (Boolean.TRUE.equals(onlyEnabled)) {
            wrapper.eq(Scale::getStatus, 1);
        }
        wrapper.orderByDesc(Scale::getCreateTime);
        return list(wrapper).stream().map(this::toVO).collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createScale(ScaleSaveRequest request) {
        if (!StringUtils.hasText(request.getScaleName())) {
            throw new RuntimeException("量表名称不能为空");
        }
        if (StringUtils.hasText(request.getQuestionJson())) {
            validateJson(request.getQuestionJson(), "题目配置");
        }
        if (StringUtils.hasText(request.getScoreRule())) {
            validateJson(request.getScoreRule(), "分级规则");
        }
        Scale scale = new Scale();
        scale.setScaleName(request.getScaleName());
        scale.setScaleCode(request.getScaleCode());
        scale.setScaleType(request.getScaleType() == null ? 5 : request.getScaleType());
        scale.setQuestionJson(request.getQuestionJson());
        scale.setScoreRule(request.getScoreRule());
        scale.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        scale.setDeleted(0);
        scale.setCreateTime(LocalDateTime.now());
        scale.setUpdateTime(LocalDateTime.now());
        save(scale);
        return scale.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateScale(Long id, ScaleSaveRequest request) {
        Scale existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("量表不存在");
        }
        if (StringUtils.hasText(request.getQuestionJson())) {
            validateJson(request.getQuestionJson(), "题目配置");
        }
        if (StringUtils.hasText(request.getScoreRule())) {
            validateJson(request.getScoreRule(), "分级规则");
        }
        Scale scale = new Scale();
        scale.setId(id);
        scale.setScaleName(request.getScaleName());
        scale.setScaleCode(request.getScaleCode());
        scale.setScaleType(request.getScaleType());
        scale.setQuestionJson(request.getQuestionJson());
        scale.setScoreRule(request.getScoreRule());
        scale.setStatus(request.getStatus());
        scale.setUpdateTime(LocalDateTime.now());
        updateById(scale);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteScale(Long id) {
        Scale existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("量表不存在");
        }
        removeById(id);
    }

    // ==================== 评测记录 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long submitRecord(ScaleRecordSaveRequest request) {
        if (request.getPatientId() == null) {
            throw new RuntimeException("请选择患者");
        }
        if (request.getScaleId() == null) {
            throw new RuntimeException("请选择量表");
        }
        Patient patient = patientMapper.selectById(request.getPatientId());
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        checkPatientPermission(patient);

        Scale scale = getById(request.getScaleId());
        if (scale == null) {
            throw new RuntimeException("量表不存在");
        }
        if (scale.getStatus() != null && scale.getStatus() == 0) {
            throw new RuntimeException("该量表已停用");
        }

        List<Integer> scores = request.getAnswerScores();
        if (scores == null || scores.isEmpty()) {
            throw new RuntimeException("答题结果不能为空");
        }
        int total = scores.stream().filter(Objects::nonNull).mapToInt(Integer::intValue).sum();
        String level = resolveLevel(scale.getScoreRule(), total);

        ScaleRecord record = new ScaleRecord();
        record.setPatientId(patient.getId());
        record.setScaleId(scale.getId());
        record.setConsultantId(UserContext.getUserId());
        record.setTotalScore(BigDecimal.valueOf(total));
        record.setResultLevel(level);
        record.setAnswerJson(writeJson(scores));
        record.setAssessDate(request.getAssessDate() == null ? LocalDateTime.now() : request.getAssessDate());
        record.setRemark(request.getRemark());
        record.setDeleted(0);
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        scaleRecordMapper.insert(record);
        return record.getId();
    }

    @Override
    public PageResult<ScaleRecordVO> pageRecords(Long patientId, Long scaleId, Integer pageNum, Integer pageSize) {
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 100);

        LambdaQueryWrapper<ScaleRecord> wrapper = new LambdaQueryWrapper<>();

        // 数据权限
        List<Long> visible = visiblePatientIds();
        if (visible != null) {
            if (visible.isEmpty()) {
                return PageResult.of(pn, ps, 0L, Collections.emptyList());
            }
            wrapper.in(ScaleRecord::getPatientId, visible);
        }
        if (patientId != null) {
            wrapper.eq(ScaleRecord::getPatientId, patientId);
        }
        if (scaleId != null) {
            wrapper.eq(ScaleRecord::getScaleId, scaleId);
        }
        wrapper.orderByDesc(ScaleRecord::getAssessDate);

        PageHelper.startPage(pn, ps);
        List<ScaleRecord> records = scaleRecordMapper.selectList(wrapper);
        PageInfo<ScaleRecord> pageInfo = new PageInfo<>(records);
        return PageResult.of(pn, ps, pageInfo.getTotal(), toRecordVOList(records));
    }

    @Override
    public ScaleRecordVO getRecordDetail(Long id) {
        ScaleRecord record = scaleRecordMapper.selectById(id);
        if (record == null) {
            throw new RuntimeException("评测记录不存在");
        }
        Patient patient = patientMapper.selectById(record.getPatientId());
        checkPatientPermission(patient);
        return toRecordVOList(Collections.singletonList(record)).get(0);
    }

    @Override
    public List<ScaleTrendPointVO> trend(Long patientId, Long scaleId) {
        if (patientId == null || scaleId == null) {
            throw new RuntimeException("患者和量表不能为空");
        }
        Patient patient = patientMapper.selectById(patientId);
        checkPatientPermission(patient);

        List<ScaleRecord> records = scaleRecordMapper.selectList(new LambdaQueryWrapper<ScaleRecord>()
                .eq(ScaleRecord::getPatientId, patientId)
                .eq(ScaleRecord::getScaleId, scaleId)
                .orderByAsc(ScaleRecord::getAssessDate));

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        return records.stream().map(r -> {
            ScaleTrendPointVO point = new ScaleTrendPointVO();
            LocalDateTime date = r.getAssessDate() == null ? r.getCreateTime() : r.getAssessDate();
            point.setDate(date == null ? null : date.toLocalDate().format(fmt));
            point.setScore(r.getTotalScore() == null ? null : r.getTotalScore().doubleValue());
            point.setLevel(r.getResultLevel());
            return point;
        }).collect(Collectors.toList());
    }

    // ==================== 私有方法 ====================

    /**
     * 按 scoreRule 解析分级
     * 规则示例：{"ranges":[{"min":0,"max":4,"level":"正常"},{"min":5,"max":9,"level":"轻度"}]}
     */
    private String resolveLevel(String scoreRule, int total) {
        if (!StringUtils.hasText(scoreRule)) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(scoreRule);
            JsonNode ranges = root.get("ranges");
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

    private void validateJson(String json, String field) {
        try {
            MAPPER.readTree(json);
        } catch (Exception e) {
            throw new RuntimeException(field + "不是合法的 JSON");
        }
    }

    private String writeJson(List<Integer> scores) {
        try {
            return MAPPER.writeValueAsString(scores);
        } catch (Exception e) {
            throw new RuntimeException("答题结果格式错误");
        }
    }

    private List<Long> visiblePatientIds() {
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role == null) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<Patient> wrapper = new LambdaQueryWrapper<>();
        if (role == ROLE_ADMIN) {
            return null;
        } else if (role == ROLE_REGION_MANAGER) {
            // 区域经理：本区域患者（医院优先 + 顾问兜底）
            return regionScopeResolver.patientIds();
        } else if (role == ROLE_DOCTOR) {
            wrapper.eq(Patient::getCurrentDoctorId, currentUserId);
        } else if (role == ROLE_CONSULTANT) {
            wrapper.eq(Patient::getCurrentConsultantId, currentUserId);
        } else if (role == ROLE_PATIENT) {
            wrapper.eq(Patient::getUserId, currentUserId);
        } else {
            return Collections.emptyList();
        }
        return patientMapper.selectList(wrapper.select(Patient::getId))
                .stream().map(Patient::getId).collect(Collectors.toList());
    }

    private void checkPatientPermission(Patient patient) {
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role == null) {
            throw new RuntimeException("未登录");
        }
        if (role == ROLE_ADMIN) {
            return;
        }
        if (role == ROLE_DOCTOR && currentUserId.equals(patient.getCurrentDoctorId())) {
            return;
        }
        if (role == ROLE_CONSULTANT && currentUserId.equals(patient.getCurrentConsultantId())) {
            return;
        }
        if (role == ROLE_PATIENT && currentUserId.equals(patient.getUserId())) {
            return;
        }
        if (role == ROLE_REGION_MANAGER && regionScopeResolver.canAccess(patient)) {
            return;
        }
        throw BizException.forbidden("无权访问该患者数据");
    }

    private ScaleVO toVO(Scale scale) {
        ScaleVO vo = new ScaleVO();
        vo.setId(scale.getId());
        vo.setScaleName(scale.getScaleName());
        vo.setScaleCode(scale.getScaleCode());
        vo.setScaleType(scale.getScaleType());
        vo.setQuestionJson(scale.getQuestionJson());
        vo.setScoreRule(scale.getScoreRule());
        vo.setStatus(scale.getStatus());
        vo.setCreateTime(scale.getCreateTime());
        return vo;
    }

    private List<ScaleRecordVO> toRecordVOList(List<ScaleRecord> records) {
        if (records == null || records.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> patientIds = records.stream().map(ScaleRecord::getPatientId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Patient> patientMap = patientIds.isEmpty() ? Collections.emptyMap()
                : patientMapper.selectBatchIds(patientIds).stream()
                        .collect(Collectors.toMap(Patient::getId, p -> p, (a, b) -> a));

        List<Long> scaleIds = records.stream().map(ScaleRecord::getScaleId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Scale> scaleMap = scaleIds.isEmpty() ? Collections.emptyMap()
                : baseMapper.selectBatchIds(scaleIds).stream()
                        .collect(Collectors.toMap(Scale::getId, s -> s, (a, b) -> a));

        List<Long> userIds = records.stream().map(ScaleRecord::getConsultantId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> nameMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .filter(u -> u.getRealName() != null)
                        .collect(Collectors.toMap(User::getId, User::getRealName, (a, b) -> a));

        return records.stream().map(r -> {
            ScaleRecordVO vo = new ScaleRecordVO();
            vo.setId(r.getId());
            vo.setPatientId(r.getPatientId());
            Patient patient = patientMap.get(r.getPatientId());
            if (patient != null) {
                vo.setPatientName(patient.getRealName());
            }
            vo.setScaleId(r.getScaleId());
            Scale scale = scaleMap.get(r.getScaleId());
            if (scale != null) {
                vo.setScaleName(scale.getScaleName());
                vo.setScaleType(scale.getScaleType());
            }
            vo.setConsultantId(r.getConsultantId());
            vo.setConsultantName(nameMap.get(r.getConsultantId()));
            vo.setTotalScore(r.getTotalScore());
            vo.setResultLevel(r.getResultLevel());
            vo.setAnswerJson(r.getAnswerJson());
            vo.setAssessDate(r.getAssessDate());
            vo.setRemark(r.getRemark());
            vo.setCreateTime(r.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }
}
