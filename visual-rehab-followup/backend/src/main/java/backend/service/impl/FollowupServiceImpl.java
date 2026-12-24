package backend.service.impl;

import backend.common.BizException;
import backend.common.UserContext;
import backend.dto.FollowupDetailItem;
import backend.dto.FollowupRecordQueryRequest;
import backend.dto.FollowupRecordSaveRequest;
import backend.dto.FollowupRecordVO;
import backend.dto.FollowupStatisticsVO;
import backend.dto.PageResult;
import backend.entity.AlertRecord;
import backend.entity.FollowupDetail;
import backend.entity.FollowupPlan;
import backend.entity.FollowupRecord;
import backend.entity.OperationLog;
import backend.entity.Patient;
import backend.entity.User;
import backend.mapper.AlertRecordMapper;
import backend.mapper.FollowupDetailMapper;
import backend.mapper.FollowupPlanMapper;
import backend.mapper.FollowupRecordMapper;
import backend.mapper.OperationLogMapper;
import backend.mapper.PatientMapper;
import backend.service.RegionScopeResolver;
import backend.mapper.UserMapper;
import backend.service.FollowupService;
import backend.utils.MaskUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class FollowupServiceImpl extends ServiceImpl<FollowupRecordMapper, FollowupRecord> implements FollowupService {

    private static final int ROLE_PATIENT = 1;
    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;
    private static final int ROLE_REGION_MANAGER = 5;

    /** 随访状态：3-已随访 */
    private static final int FOLLOWUP_STATUS_DONE = 3;

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private FollowupDetailMapper followupDetailMapper;

    @Autowired
    private FollowupPlanMapper followupPlanMapper;

    @Autowired
    private AlertRecordMapper alertRecordMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private OperationLogMapper operationLogMapper;

    @Autowired
    private RegionScopeResolver regionScopeResolver;

    @Override
    public PageResult<FollowupRecordVO> pageQuery(FollowupRecordQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<FollowupRecord> wrapper = new LambdaQueryWrapper<>();

        // 数据权限
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role != null && role == ROLE_ADMIN) {
            if (request.getConsultantId() != null) {
                wrapper.eq(FollowupRecord::getConsultantId, request.getConsultantId());
            }
            if (request.getDoctorId() != null) {
                wrapper.eq(FollowupRecord::getDoctorId, request.getDoctorId());
            }
        } else if (role != null && role == ROLE_DOCTOR) {
            wrapper.eq(FollowupRecord::getDoctorId, currentUserId);
        } else if (role != null && role == ROLE_CONSULTANT) {
            wrapper.eq(FollowupRecord::getConsultantId, currentUserId);
        } else if (role != null && role == ROLE_PATIENT) {
            List<Long> myPatientIds = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                            .eq(Patient::getUserId, currentUserId).select(Patient::getId))
                    .stream().map(Patient::getId).collect(Collectors.toList());
            if (myPatientIds.isEmpty()) {
                return PageResult.of(pageNum, pageSize, 0L, Collections.emptyList());
            }
            wrapper.in(FollowupRecord::getPatientId, myPatientIds);
        } else if (role != null && role == ROLE_REGION_MANAGER) {
            wrapper.inSql(FollowupRecord::getPatientId, regionScopeResolver.patientScopeSql());
        } else {
            wrapper.eq(FollowupRecord::getId, -1L);
        }

        // 患者姓名模糊搜索
        if (StringUtils.hasText(request.getKeyword())) {
            List<Long> matchedIds = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                            .like(Patient::getRealName, request.getKeyword().trim())
                            .select(Patient::getId))
                    .stream().map(Patient::getId).collect(Collectors.toList());
            if (matchedIds.isEmpty()) {
                return PageResult.of(pageNum, pageSize, 0L, Collections.emptyList());
            }
            wrapper.in(FollowupRecord::getPatientId, matchedIds);
        }
        if (request.getPatientId() != null) {
            wrapper.eq(FollowupRecord::getPatientId, request.getPatientId());
        }
        if (request.getFollowupType() != null) {
            wrapper.eq(FollowupRecord::getFollowupType, request.getFollowupType());
        }
        if (request.getIsAbnormal() != null) {
            wrapper.eq(FollowupRecord::getIsAbnormal, request.getIsAbnormal());
        }
        if (request.getStartDate() != null) {
            wrapper.ge(FollowupRecord::getFollowupDate, request.getStartDate().atStartOfDay());
        }
        if (request.getEndDate() != null) {
            wrapper.lt(FollowupRecord::getFollowupDate, request.getEndDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc(FollowupRecord::getFollowupDate);

        PageHelper.startPage(pageNum, pageSize);
        List<FollowupRecord> records = list(wrapper);
        PageInfo<FollowupRecord> pageInfo = new PageInfo<>(records);

        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(records, false));
    }

    @Override
    public FollowupRecordVO getDetail(Long id) {
        FollowupRecord record = getById(id);
        if (record == null) {
            throw new RuntimeException("随访记录不存在");
        }
        checkRecordPermission(record);
        List<FollowupRecordVO> voList = toVOList(Collections.singletonList(record), true);
        return voList.get(0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(FollowupRecordSaveRequest request) {
        if (request.getPatientId() == null) {
            throw new RuntimeException("请选择患者");
        }
        Patient patient = patientMapper.selectById(request.getPatientId());
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        checkPatientPermission(patient);

        FollowupRecord record = new FollowupRecord();
        record.setPatientId(patient.getId());
        record.setConsultantId(UserContext.getUserId());
        record.setDoctorId(patient.getCurrentDoctorId());
        record.setHospitalId(patient.getHospitalId());
        record.setTemplateId(request.getTemplateId());
        record.setFollowupType(request.getFollowupType() == null ? 2 : request.getFollowupType());
        record.setFollowupDate(request.getFollowupDate() == null ? LocalDateTime.now() : request.getFollowupDate());
        record.setContentSummary(request.getContentSummary());
        record.setAudioUrl(request.getAudioUrl());
        record.setSymptomText(request.getSymptomText());
        record.setComplianceScore(request.getComplianceScore());
        record.setCompletionRate(request.getCompletionRate());
        record.setIsAbnormal(request.getIsAbnormal() == null ? 0 : request.getIsAbnormal());
        record.setNextFollowupDate(request.getNextFollowupDate());
        record.setRemark(request.getRemark());
        record.setDeleted(0);
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        save(record);

        saveDetails(record, request);
        syncPatientAndPlan(patient, request);

        if (record.getIsAbnormal() == 1) {
            createAbnormalAlert(patient, record, request);
        }
        writeOperationLog(record.getId(), "followup_create", "新增随访记录");
        return record.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, FollowupRecordSaveRequest request) {
        FollowupRecord existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("随访记录不存在");
        }
        checkRecordPermission(existing);

        Patient patient = patientMapper.selectById(existing.getPatientId());
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }

        FollowupRecord record = new FollowupRecord();
        record.setId(id);
        record.setTemplateId(request.getTemplateId());
        record.setFollowupType(request.getFollowupType());
        record.setFollowupDate(request.getFollowupDate());
        record.setContentSummary(request.getContentSummary());
        record.setAudioUrl(request.getAudioUrl());
        record.setSymptomText(request.getSymptomText());
        record.setComplianceScore(request.getComplianceScore());
        record.setCompletionRate(request.getCompletionRate());
        record.setIsAbnormal(request.getIsAbnormal());
        record.setNextFollowupDate(request.getNextFollowupDate());
        record.setRemark(request.getRemark());
        record.setUpdateTime(LocalDateTime.now());
        updateById(record);

        // 重写明细
        followupDetailMapper.delete(new LambdaQueryWrapper<FollowupDetail>()
                .eq(FollowupDetail::getRecordId, id));
        FollowupRecord merged = getById(id);
        saveDetails(merged, request);

        syncPatientAndPlan(patient, request);
        if (merged.getIsAbnormal() != null && merged.getIsAbnormal() == 1
                && (existing.getIsAbnormal() == null || existing.getIsAbnormal() == 0)) {
            createAbnormalAlert(patient, merged, request);
        }
        writeOperationLog(id, "followup_update", "修改随访记录");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        FollowupRecord existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("随访记录不存在");
        }
        checkRecordPermission(existing);
        removeById(id);
        writeOperationLog(id, "followup_delete", "删除随访记录");
    }

    @Override
    public FollowupStatisticsVO statistics() {
        FollowupStatisticsVO vo = new FollowupStatisticsVO();

        LambdaQueryWrapper<FollowupRecord> todayWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper<FollowupRecord> monthWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper<FollowupRecord> totalWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper<FollowupRecord> abnormalWrapper = new LambdaQueryWrapper<>();
        applyRecordScope(todayWrapper);
        applyRecordScope(monthWrapper);
        applyRecordScope(totalWrapper);
        applyRecordScope(abnormalWrapper);

        LocalDate today = LocalDate.now();
        todayWrapper.ge(FollowupRecord::getFollowupDate, today.atStartOfDay())
                .lt(FollowupRecord::getFollowupDate, today.plusDays(1).atStartOfDay());
        monthWrapper.ge(FollowupRecord::getFollowupDate, today.withDayOfMonth(1).atStartOfDay());
        abnormalWrapper.ge(FollowupRecord::getFollowupDate, today.withDayOfMonth(1).atStartOfDay())
                .eq(FollowupRecord::getIsAbnormal, 1);

        vo.setTodayCount(count(todayWrapper));
        vo.setMonthCount(count(monthWrapper));
        vo.setTotalCount(count(totalWrapper));
        vo.setAbnormalCount(count(abnormalWrapper));

        // 患者维度统计
        LambdaQueryWrapper<Patient> pendingWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper<Patient> warningWrapper = new LambdaQueryWrapper<>();
        applyPatientScope(pendingWrapper);
        applyPatientScope(warningWrapper);
        pendingWrapper.in(Patient::getFollowupStatus, 1, 2);
        warningWrapper.and(w -> w.eq(Patient::getFollowupStatus, 4).or().eq(Patient::getStatus, 1));

        vo.setPendingPatientCount(patientMapper.selectCount(pendingWrapper));
        vo.setWarningPatientCount(patientMapper.selectCount(warningWrapper));
        return vo;
    }

    // ==================== 私有方法 ====================

    private void saveDetails(FollowupRecord record, FollowupRecordSaveRequest request) {
        if (request.getDetails() == null || request.getDetails().isEmpty()) {
            return;
        }
        for (FollowupDetailItem item : request.getDetails()) {
            FollowupDetail detail = new FollowupDetail();
            detail.setRecordId(record.getId());
            detail.setPatientId(record.getPatientId());
            detail.setQuestionItem(item.getQuestionItem());
            detail.setAnswerContent(item.getAnswerContent());
            detail.setAnswerScore(item.getAnswerScore());
            detail.setOperationSource(record.getFollowupType());
            detail.setCreateTime(LocalDateTime.now());
            followupDetailMapper.insert(detail);
        }
    }

    /**
     * 联动：更新患者随访状态/依从性/下次随访日期，并维护随访计划
     */
    private void syncPatientAndPlan(Patient patient, FollowupRecordSaveRequest request) {
        Patient upd = new Patient();
        upd.setId(patient.getId());
        upd.setFollowupStatus(FOLLOWUP_STATUS_DONE);
        if (request.getComplianceScore() != null) {
            upd.setFollowupCompliance(request.getComplianceScore());
        }
        if (request.getNextFollowupDate() != null) {
            upd.setNextFollowupDate(request.getNextFollowupDate());
        }
        // 仅当此前是流失预警时恢复正常
        if (patient.getStatus() != null && patient.getStatus() == 1) {
            upd.setStatus(0);
        }
        upd.setUpdateTime(LocalDateTime.now());
        patientMapper.updateById(upd);

        // 维护随访计划：旧计划置完成，新计划置执行中
        if (request.getNextFollowupDate() != null) {
            List<FollowupPlan> activePlans = followupPlanMapper.selectList(new LambdaQueryWrapper<FollowupPlan>()
                    .eq(FollowupPlan::getPatientId, patient.getId())
                    .in(FollowupPlan::getPlanStatus, 1, 2));
            for (FollowupPlan plan : activePlans) {
                plan.setPlanStatus(3);
                plan.setUpdateTime(LocalDateTime.now());
                followupPlanMapper.updateById(plan);
            }

            FollowupPlan newPlan = new FollowupPlan();
            newPlan.setPatientId(patient.getId());
            newPlan.setConsultantId(patient.getCurrentConsultantId());
            newPlan.setNextFollowupDate(request.getNextFollowupDate());
            newPlan.setFollowupFrequency("按计划");
            newPlan.setPlanStatus(1);
            newPlan.setRemindTime(request.getNextFollowupDate().minusDays(1).atStartOfDay());
            newPlan.setDeleted(0);
            newPlan.setCreateTime(LocalDateTime.now());
            newPlan.setUpdateTime(LocalDateTime.now());
            followupPlanMapper.insert(newPlan);
        }
    }

    /**
     * 异常随访生成预警
     */
    private void createAbnormalAlert(Patient patient, FollowupRecord record, FollowupRecordSaveRequest request) {
        AlertRecord alert = new AlertRecord();
        alert.setAlertType(3);
        alert.setRuleCode("FOLLOWUP_ABNORMAL");
        alert.setPatientId(patient.getId());
        alert.setConsultantId(record.getConsultantId());
        alert.setEvidenceJson("{\"rule\":\"FOLLOWUP_ABNORMAL\",\"followupRecordId\":" + record.getId() + "}");
        String summary = request.getContentSummary();
        if (summary != null && summary.length() > 50) {
            summary = summary.substring(0, 50);
        }
        alert.setAlertContent("随访发现异常：" + (summary == null ? "未填写内容" : summary));
        alert.setAlertLevel(2);
        alert.setHandleStatus(0);
        alert.setCreateTime(LocalDateTime.now());
        alertRecordMapper.insert(alert);
    }

    private void applyRecordScope(LambdaQueryWrapper<FollowupRecord> wrapper) {
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role == null) {
            wrapper.eq(FollowupRecord::getId, -1L);
        } else if (role == ROLE_DOCTOR) {
            wrapper.eq(FollowupRecord::getDoctorId, currentUserId);
        } else if (role == ROLE_CONSULTANT) {
            wrapper.eq(FollowupRecord::getConsultantId, currentUserId);
        } else if (role == ROLE_PATIENT) {
            List<Long> ids = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                            .eq(Patient::getUserId, currentUserId).select(Patient::getId))
                    .stream().map(Patient::getId).collect(Collectors.toList());
            if (ids.isEmpty()) {
                wrapper.eq(FollowupRecord::getId, -1L);
            } else {
                wrapper.in(FollowupRecord::getPatientId, ids);
            }
        } else if (role == ROLE_REGION_MANAGER) {
            wrapper.inSql(FollowupRecord::getPatientId, regionScopeResolver.patientScopeSql());
        }
    }

    private void applyPatientScope(LambdaQueryWrapper<Patient> wrapper) {
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role == null) {
            wrapper.eq(Patient::getId, -1L);
        } else if (role == ROLE_DOCTOR) {
            wrapper.eq(Patient::getCurrentDoctorId, currentUserId);
        } else if (role == ROLE_CONSULTANT) {
            wrapper.eq(Patient::getCurrentConsultantId, currentUserId);
        } else if (role == ROLE_PATIENT) {
            wrapper.eq(Patient::getUserId, currentUserId);
        } else if (role == ROLE_REGION_MANAGER) {
            wrapper.inSql(Patient::getId, regionScopeResolver.patientScopeSql());
        }
    }

    private void checkPatientPermission(Patient patient) {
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
        throw BizException.forbidden("无权操作该患者");
    }

    private void checkRecordPermission(FollowupRecord record) {
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role == null) {
            throw new RuntimeException("未登录");
        }
        if (role == ROLE_ADMIN) {
            return;
        }
        if (role == ROLE_DOCTOR && currentUserId.equals(record.getDoctorId())) {
            return;
        }
        if (role == ROLE_CONSULTANT && currentUserId.equals(record.getConsultantId())) {
            return;
        }
        if (role == ROLE_PATIENT) {
            Patient patient = patientMapper.selectById(record.getPatientId());
            if (patient != null && currentUserId.equals(patient.getUserId())) {
                return;
            }
        }
        if (role == ROLE_REGION_MANAGER
                && regionScopeResolver.canAccess(patientMapper.selectById(record.getPatientId()))) {
            return;
        }
        throw BizException.forbidden("无权访问该随访记录");
    }

    private List<FollowupRecordVO> toVOList(List<FollowupRecord> records, boolean withDetails) {
        if (records == null || records.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> patientIds = records.stream().map(FollowupRecord::getPatientId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Patient> patientMap = patientIds.isEmpty() ? Collections.emptyMap()
                : patientMapper.selectBatchIds(patientIds).stream()
                        .collect(Collectors.toMap(Patient::getId, p -> p, (a, b) -> a));

        List<Long> userIds = records.stream()
                .flatMap(r -> java.util.stream.Stream.of(r.getConsultantId(), r.getDoctorId()))
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> nameMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .filter(u -> u.getRealName() != null)
                        .collect(Collectors.toMap(User::getId, User::getRealName, (a, b) -> a));

        Map<Long, List<FollowupDetail>> detailMap;
        if (withDetails) {
            List<Long> recordIds = records.stream().map(FollowupRecord::getId).collect(Collectors.toList());
            detailMap = followupDetailMapper.selectList(new LambdaQueryWrapper<FollowupDetail>()
                            .in(FollowupDetail::getRecordId, recordIds))
                    .stream().collect(Collectors.groupingBy(FollowupDetail::getRecordId));
        } else {
            detailMap = Collections.emptyMap();
        }

        return records.stream().map(r -> {
            FollowupRecordVO vo = new FollowupRecordVO();
            vo.setId(r.getId());
            vo.setPatientId(r.getPatientId());
            Patient patient = patientMap.get(r.getPatientId());
            if (patient != null) {
                vo.setPatientName(patient.getRealName());
                vo.setPatientPhone(MaskUtil.maskPhone(patient.getPhone()));
            }
            vo.setConsultantId(r.getConsultantId());
            vo.setConsultantName(nameMap.get(r.getConsultantId()));
            vo.setDoctorId(r.getDoctorId());
            vo.setDoctorName(nameMap.get(r.getDoctorId()));
            vo.setTemplateId(r.getTemplateId());
            vo.setFollowupType(r.getFollowupType());
            vo.setFollowupDate(r.getFollowupDate());
            vo.setContentSummary(r.getContentSummary());
            vo.setAudioUrl(r.getAudioUrl());
            vo.setSymptomText(r.getSymptomText());
            vo.setComplianceScore(r.getComplianceScore());
            vo.setCompletionRate(r.getCompletionRate());
            vo.setIsAbnormal(r.getIsAbnormal());
            vo.setNextFollowupDate(r.getNextFollowupDate());
            vo.setRemark(r.getRemark());
            vo.setCreateTime(r.getCreateTime());

            if (withDetails) {
                List<FollowupDetail> details = detailMap.getOrDefault(r.getId(), Collections.emptyList());
                vo.setDetails(details.stream().map(d -> {
                    FollowupDetailItem item = new FollowupDetailItem();
                    item.setQuestionItem(d.getQuestionItem());
                    item.setAnswerContent(d.getAnswerContent());
                    item.setAnswerScore(d.getAnswerScore());
                    return item;
                }).collect(Collectors.toList()));
            }
            return vo;
        }).collect(Collectors.toList());
    }

    private void writeOperationLog(Long targetId, String operationType, String description) {
        try {
            OperationLog log = new OperationLog();
            log.setUserId(UserContext.getUserId());
            log.setRoleType(UserContext.getRole());
            log.setModule("followup");
            log.setOperationType(operationType);
            log.setTargetId(targetId);
            log.setOperationDescription(description);
            log.setStatus(1);
            log.setCreateTime(LocalDateTime.now());

            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest req = attrs.getRequest();
                log.setRequestMethod(req.getMethod());
                log.setRequestUrl(req.getRequestURI());
                log.setIpAddress(getClientIp(req));
                log.setUserAgent(req.getHeader("User-Agent"));
            }
            operationLogMapper.insert(log);
        } catch (Exception e) {
            // 日志失败不影响主流程
        }
    }

    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(ip) && !"unknown".equalsIgnoreCase(ip)) {
            int idx = ip.indexOf(',');
            return idx > 0 ? ip.substring(0, idx).trim() : ip.trim();
        }
        ip = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(ip) && !"unknown".equalsIgnoreCase(ip)) {
            return ip.trim();
        }
        return request.getRemoteAddr();
    }
}
