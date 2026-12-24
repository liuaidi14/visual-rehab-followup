package backend.service.impl;

import backend.common.BizException;
import backend.common.UserContext;
import backend.dto.PageResult;
import backend.dto.PatientQueryRequest;
import backend.dto.PatientSaveRequest;
import backend.dto.PatientVO;
import backend.entity.FollowupPlan;
import backend.entity.OperationLog;
import backend.entity.Patient;
import backend.service.RegionScopeResolver;
import backend.entity.PatientDoctor;
import backend.entity.User;
import backend.mapper.FollowupPlanMapper;
import backend.mapper.OperationLogMapper;
import backend.mapper.PatientDoctorMapper;
import backend.mapper.PatientMapper;
import backend.mapper.UserMapper;
import backend.service.PatientService;
import backend.utils.MaskUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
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
import java.time.Period;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PatientServiceImpl extends ServiceImpl<PatientMapper, Patient> implements PatientService {

    /** 角色常量 */
    private static final int ROLE_PATIENT = 1;
    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;
    private static final int ROLE_REGION_MANAGER = 5;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private OperationLogMapper operationLogMapper;

    @Autowired
    private PatientDoctorMapper patientDoctorMapper;

    @Autowired
    private FollowupPlanMapper followupPlanMapper;

    @Autowired
    private RegionScopeResolver regionScopeResolver;

    @Autowired
    private backend.service.BlacklistService blacklistService;

    @Override
    public PageResult<PatientVO> pageQuery(PatientQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<Patient> wrapper = buildQueryWrapper(request);

        PageHelper.startPage(pageNum, pageSize);
        List<Patient> patients = list(wrapper);
        PageInfo<Patient> pageInfo = new PageInfo<>(patients);

        List<PatientVO> voList = toVOList(patients);
        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), voList);
    }

    @Override
    public PatientVO getDetail(Long id) {
        Patient patient = getById(id);
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        checkDataPermission(patient);
        return toVOList(Collections.singletonList(patient)).get(0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(PatientSaveRequest request) {
        if (!StringUtils.hasText(request.getRealName())) {
            throw new RuntimeException("患者姓名不能为空");
        }
        if (!StringUtils.hasText(request.getPhone())) {
            throw new RuntimeException("患者手机号不能为空");
        }
        // 飞单黑名单拦截
        String hit = blacklistService.matchBlacklist(request.getPhone(), request.getIdCardNo());
        if (hit != null) {
            throw new RuntimeException("建档被拦截：" + hit);
        }
        // 手机号查重
        long exists = count(new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, request.getPhone()));
        if (exists > 0) {
            throw new RuntimeException("该手机号的患者已存在");
        }

        Patient patient = new Patient();
        patient.setUserId(request.getUserId());
        patient.setHospitalId(request.getHospitalId());
        patient.setMedicalRecordNo(request.getMedicalRecordNo());
        patient.setRealName(request.getRealName());
        patient.setPhone(request.getPhone());
        patient.setBirthDate(request.getBirthDate());
        patient.setIdCardNo(request.getIdCardNo());
        patient.setPrimaryDisease(request.getPrimaryDisease());
        patient.setSecondaryDisease(request.getSecondaryDisease());
        patient.setVisualAcuityLeft(request.getVisualAcuityLeft());
        patient.setVisualAcuityRight(request.getVisualAcuityRight());

        // 数据归属：未指定时自动归属当前登录人（防飞单核心）
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        Long consultantId = request.getCurrentConsultantId();
        Long doctorId = request.getCurrentDoctorId();
        if (consultantId == null && role != null && role == ROLE_CONSULTANT) {
            consultantId = currentUserId;
        }
        if (doctorId == null && role != null && role == ROLE_DOCTOR) {
            doctorId = currentUserId;
        }
        patient.setCurrentDoctorId(doctorId);
        patient.setCurrentConsultantId(consultantId);

        patient.setBelongStatus(request.getBelongStatus() == null ? 1 : request.getBelongStatus());
        patient.setFollowupStatus(request.getFollowupStatus() == null ? 1 : request.getFollowupStatus());
        patient.setFollowupCompliance(request.getFollowupCompliance());
        patient.setNextFollowupDate(request.getNextFollowupDate());
        patient.setSource(request.getSource());
        patient.setRemark(request.getRemark());
        patient.setStatus(0);
        patient.setDeleted(0);
        patient.setCreateTime(LocalDateTime.now());
        patient.setUpdateTime(LocalDateTime.now());
        save(patient);
        return patient.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, PatientSaveRequest request) {
        Patient existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("患者不存在");
        }
        checkDataPermission(existing);

        // 更换手机号时校验黑名单
        boolean phoneChanged = StringUtils.hasText(request.getPhone())
                && !request.getPhone().equals(existing.getPhone());
        if (phoneChanged) {
            String hit = blacklistService.matchBlacklist(request.getPhone(), null);
            if (hit != null) {
                throw new RuntimeException("修改被拦截：" + hit);
            }
        }

        Patient patient = new Patient();
        patient.setId(id);
        patient.setHospitalId(request.getHospitalId());
        patient.setMedicalRecordNo(request.getMedicalRecordNo());
        patient.setRealName(request.getRealName());
        patient.setPhone(request.getPhone());
        patient.setBirthDate(request.getBirthDate());
        patient.setIdCardNo(request.getIdCardNo());
        patient.setPrimaryDisease(request.getPrimaryDisease());
        patient.setSecondaryDisease(request.getSecondaryDisease());
        patient.setVisualAcuityLeft(request.getVisualAcuityLeft());
        patient.setVisualAcuityRight(request.getVisualAcuityRight());
        patient.setCurrentDoctorId(request.getCurrentDoctorId());
        patient.setCurrentConsultantId(request.getCurrentConsultantId());
        patient.setBelongStatus(request.getBelongStatus());
        patient.setFollowupStatus(request.getFollowupStatus());
        patient.setFollowupCompliance(request.getFollowupCompliance());
        patient.setNextFollowupDate(request.getNextFollowupDate());
        patient.setSource(request.getSource());
        patient.setRemark(request.getRemark());
        patient.setUpdateTime(LocalDateTime.now());
        updateById(patient);

        // 归属变更审计（防飞单留痕）
        recordOwnerChange(existing, request);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Patient existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("患者不存在");
        }
        checkDataPermission(existing);
        removeById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void close(Long id, String reason) {
        Patient patient = getById(id);
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        checkDataPermission(patient);
        if (patient.getStatus() != null && patient.getStatus() == 3) {
            throw new RuntimeException("该患者已结案");
        }

        Patient upd = new Patient();
        upd.setId(id);
        upd.setStatus(3);
        upd.setFollowupStatus(3);
        upd.setClosedAt(LocalDateTime.now());
        upd.setCloseReason(reason);
        upd.setUpdateTime(LocalDateTime.now());
        updateById(upd);

        // 结案即终止在途随访计划，避免继续生成逾期提醒
        LambdaQueryWrapper<FollowupPlan> planWrapper = new LambdaQueryWrapper<FollowupPlan>()
                .eq(FollowupPlan::getPatientId, id)
                .in(FollowupPlan::getPlanStatus, 1, 2);
        for (FollowupPlan plan : followupPlanMapper.selectList(planWrapper)) {
            plan.setPlanStatus(3);
            plan.setUpdateTime(LocalDateTime.now());
            followupPlanMapper.updateById(plan);
        }

        writeOperationLog(id, "patient_close", "患者结案：" + (reason == null || reason.isBlank() ? "未填写原因" : reason));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reopen(Long id) {
        Patient patient = getById(id);
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        checkDataPermission(patient);

        // updateById 会忽略 null 字段，这里用 UpdateWrapper 显式清空结案信息
        update(new LambdaUpdateWrapper<Patient>()
                .eq(Patient::getId, id)
                .set(Patient::getStatus, 0)
                .set(Patient::getFollowupStatus, 1)
                .set(Patient::getClosedAt, null)
                .set(Patient::getCloseReason, null)
                .set(Patient::getUpdateTime, LocalDateTime.now()));

        writeOperationLog(id, "patient_reopen", "撤销结案，恢复在管");
    }

    @Override
    public String viewFullPhone(Long id) {
        Patient patient = getById(id);
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        checkDataPermission(patient);
        writeOperationLog(id, "view_full_phone", "查看完整手机号");
        return patient.getPhone();
    }

    // ==================== 私有方法 ====================

    /**
     * 记录患者归属变更（防飞单审计）
     */
    private void recordOwnerChange(Patient before, PatientSaveRequest request) {
        Long newDoctorId = request.getCurrentDoctorId() != null ? request.getCurrentDoctorId() : before.getCurrentDoctorId();
        Long newConsultantId = request.getCurrentConsultantId() != null ? request.getCurrentConsultantId() : before.getCurrentConsultantId();

        boolean doctorChanged = !java.util.Objects.equals(before.getCurrentDoctorId(), newDoctorId);
        boolean consultantChanged = !java.util.Objects.equals(before.getCurrentConsultantId(), newConsultantId);
        if (!doctorChanged && !consultantChanged) {
            return;
        }

        Integer role = UserContext.getRole();
        PatientDoctor record = new PatientDoctor();
        record.setPatientId(before.getId());
        record.setBeforeUserId(before.getCurrentConsultantId() != null ? before.getCurrentConsultantId() : before.getCurrentDoctorId());
        record.setAfterUserId(newConsultantId != null ? newConsultantId : newDoctorId);
        record.setChangeType(role != null && role == ROLE_ADMIN ? 1 : 3);
        record.setChangeReason(role != null && role == ROLE_ADMIN ? "管理员调整归属" : "责任人变更");
        record.setOperatorId(UserContext.getUserId());
        record.setCreateTime(LocalDateTime.now());
        patientDoctorMapper.insert(record);
    }

    /**
     * 构建查询条件（含数据权限隔离）
     */
    private LambdaQueryWrapper<Patient> buildQueryWrapper(PatientQueryRequest request) {
        LambdaQueryWrapper<Patient> wrapper = new LambdaQueryWrapper<>();

        // 数据权限隔离
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role != null && role == ROLE_ADMIN) {
            // 管理员：全量，可按医院筛
            if (request.getHospitalId() != null) {
                wrapper.eq(Patient::getHospitalId, request.getHospitalId());
            }
        } else if (role != null && role == ROLE_DOCTOR) {
            wrapper.eq(Patient::getCurrentDoctorId, currentUserId);
        } else if (role != null && role == ROLE_CONSULTANT) {
            wrapper.eq(Patient::getCurrentConsultantId, currentUserId);
        } else if (role != null && role == ROLE_PATIENT) {
            wrapper.eq(Patient::getUserId, currentUserId);
        } else if (role != null && role == ROLE_REGION_MANAGER) {
            applyRegionScope(wrapper);
        } else {
            // 未知角色，强制不可见
            wrapper.eq(Patient::getId, -1L);
        }

        // 关键词搜索：姓名 / 手机号 / 病历号
        if (StringUtils.hasText(request.getKeyword())) {
            String kw = request.getKeyword().trim();
            wrapper.and(w -> w.like(Patient::getRealName, kw)
                    .or().like(Patient::getPhone, kw)
                    .or().like(Patient::getMedicalRecordNo, kw));
        }
        if (request.getFollowupStatus() != null) {
            wrapper.eq(Patient::getFollowupStatus, request.getFollowupStatus());
        }
        if (StringUtils.hasText(request.getDisease())) {
            wrapper.like(Patient::getPrimaryDisease, request.getDisease().trim());
        }
        if (StringUtils.hasText(request.getSource())) {
            wrapper.eq(Patient::getSource, request.getSource().trim());
        }
        if (request.getBelongStatus() != null) {
            wrapper.eq(Patient::getBelongStatus, request.getBelongStatus());
        }
        if (request.getConsultantId() != null && role != null && role == ROLE_ADMIN) {
            wrapper.eq(Patient::getCurrentConsultantId, request.getConsultantId());
        }
        if (request.getDoctorId() != null && role != null && role == ROLE_ADMIN) {
            wrapper.eq(Patient::getCurrentDoctorId, request.getDoctorId());
        }

        wrapper.orderByDesc(Patient::getUpdateTime);
        return wrapper;
    }

    /**
     * 校验当前登录人是否有权访问该患者
     */
    private void checkDataPermission(Patient patient) {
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
        throw BizException.forbidden("无权访问该患者档案");
    }

    /** 区域经理：只取本区域患者；未配置区域时子查询为空，一条也看不到 */
    private void applyRegionScope(LambdaQueryWrapper<Patient> wrapper) {
        wrapper.inSql(Patient::getId, regionScopeResolver.patientScopeSql());
    }

    /**
     * 实体转 VO（手机号/身份证脱敏 + 填充医生/顾问姓名）
     */
    private List<PatientVO> toVOList(List<Patient> patients) {
        if (patients == null || patients.isEmpty()) {
            return Collections.emptyList();
        }
        // 批量查询医生/顾问姓名，避免 N+1
        List<Long> userIds = patients.stream()
                .flatMap(p -> java.util.stream.Stream.of(p.getCurrentDoctorId(), p.getCurrentConsultantId()))
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, String> nameMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .filter(u -> u.getRealName() != null)
                        .collect(Collectors.toMap(User::getId, User::getRealName, (a, b) -> a));

        return patients.stream().map(p -> {
            PatientVO vo = new PatientVO();
            vo.setId(p.getId());
            vo.setUserId(p.getUserId());
            vo.setHospitalId(p.getHospitalId());
            vo.setMedicalRecordNo(p.getMedicalRecordNo());
            vo.setRealName(p.getRealName());
            vo.setPhone(MaskUtil.maskPhone(p.getPhone()));
            vo.setBirthDate(p.getBirthDate());
            vo.setIdCardNo(MaskUtil.maskIdCard(p.getIdCardNo()));
            if (p.getBirthDate() != null) {
                vo.setAge(Period.between(p.getBirthDate(), LocalDate.now()).getYears());
            }
            vo.setPrimaryDisease(p.getPrimaryDisease());
            vo.setSecondaryDisease(p.getSecondaryDisease());
            vo.setVisualAcuityLeft(p.getVisualAcuityLeft());
            vo.setVisualAcuityRight(p.getVisualAcuityRight());
            vo.setCurrentDoctorId(p.getCurrentDoctorId());
            vo.setCurrentDoctorName(nameMap.get(p.getCurrentDoctorId()));
            vo.setCurrentConsultantId(p.getCurrentConsultantId());
            vo.setCurrentConsultantName(nameMap.get(p.getCurrentConsultantId()));
            vo.setBelongStatus(p.getBelongStatus());
            vo.setFollowupStatus(p.getFollowupStatus());
            vo.setFollowupCompliance(p.getFollowupCompliance());
            vo.setNextFollowupDate(p.getNextFollowupDate());
            vo.setSource(p.getSource());
            vo.setStatus(p.getStatus());
            vo.setClosedAt(p.getClosedAt());
            vo.setCloseReason(p.getCloseReason());
            vo.setRemark(p.getRemark());
            vo.setCreateTime(p.getCreateTime());
            vo.setUpdateTime(p.getUpdateTime());
            return vo;
        }).collect(Collectors.toList());
    }

    /**
     * 写操作日志（防飞单审计）
     */
    private void writeOperationLog(Long patientId, String operationType, String description) {
        try {
            OperationLog log = new OperationLog();
            log.setUserId(UserContext.getUserId());
            log.setRoleType(UserContext.getRole());
            log.setModule("patient");
            log.setOperationType(operationType);
            log.setTargetId(patientId);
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
