package backend.service.impl;

import backend.common.UserContext;
import backend.dto.AdminUserQueryRequest;
import backend.dto.AdminUserSaveRequest;
import backend.dto.AdminUserVO;
import backend.dto.PageResult;
import backend.dto.ResignRequest;
import backend.entity.Hospital;
import backend.entity.OperationLog;
import backend.entity.Patient;
import backend.entity.PatientDoctor;
import backend.entity.User;
import backend.mapper.HospitalMapper;
import backend.mapper.OperationLogMapper;
import backend.mapper.PatientDoctorMapper;
import backend.mapper.PatientMapper;
import backend.mapper.UserMapper;
import backend.service.UserAdminService;
import backend.utils.MaskUtil;
import backend.utils.PasswordUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class UserAdminServiceImpl extends ServiceImpl<UserMapper, User> implements UserAdminService {

    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private PatientDoctorMapper patientDoctorMapper;

    @Autowired
    private HospitalMapper hospitalMapper;

    @Autowired
    private OperationLogMapper operationLogMapper;

    @Override
    public PageResult<AdminUserVO> pageQuery(AdminUserQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(request.getKeyword())) {
            String kw = request.getKeyword().trim();
            wrapper.and(w -> w.like(User::getUsername, kw)
                    .or().like(User::getRealName, kw)
                    .or().like(User::getPhone, kw)
                    .or().like(User::getEmployeeNo, kw));
        }
        if (request.getRole() != null) {
            wrapper.eq(User::getRole, request.getRole());
        }
        if (request.getHospitalId() != null) {
            wrapper.eq(User::getHospitalId, request.getHospitalId());
        }
        if (request.getDepartmentId() != null) {
            wrapper.eq(User::getDepartmentId, request.getDepartmentId());
        }
        if (request.getAccountStatus() != null) {
            wrapper.eq(User::getAccountStatus, request.getAccountStatus());
        }
        wrapper.orderByDesc(User::getCreateTime);

        PageHelper.startPage(pageNum, pageSize);
        List<User> users = list(wrapper);
        PageInfo<User> pageInfo = new PageInfo<>(users);

        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(users));
    }

    @Override
    public AdminUserVO detail(Long id) {
        User user = getById(id);
        if (user == null) {
            throw new RuntimeException("用户不存在");
        }
        return toVOList(Collections.singletonList(user)).get(0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(AdminUserSaveRequest request) {
        if (!StringUtils.hasText(request.getUsername())) {
            throw new RuntimeException("用户名不能为空");
        }
        if (!StringUtils.hasText(request.getPassword())) {
            throw new RuntimeException("初始密码不能为空");
        }
        if (request.getRole() == null) {
            throw new RuntimeException("请选择角色");
        }
        validateRegion(request.getRole(), request.getRegionCode());
        long exists = count(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, request.getUsername()));
        if (exists > 0) {
            throw new RuntimeException("用户名已存在");
        }
        if (StringUtils.hasText(request.getPhone())) {
            long phoneExists = count(new LambdaQueryWrapper<User>()
                    .eq(User::getPhone, request.getPhone()));
            if (phoneExists > 0) {
                throw new RuntimeException("手机号已被使用");
            }
        }

        User user = new User();
        user.setUsername(request.getUsername());
        user.setPassword(PasswordUtil.encode(request.getPassword()));
        user.setRealName(request.getRealName());
        user.setPhone(request.getPhone());
        user.setGender(request.getGender());
        user.setAvatarUrl(request.getAvatarUrl());
        user.setRole(request.getRole());
        user.setRegionCode(normalizeRegion(request.getRegionCode()));
        user.setHospitalId(request.getHospitalId());
        user.setDepartmentId(request.getDepartmentId());
        user.setTeamId(request.getTeamId());
        user.setEmployeeNo(request.getEmployeeNo());
        user.setAccountStatus(1);
        user.setRemark(request.getRemark());
        user.setDeleted(0);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        save(user);
        return user.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, AdminUserSaveRequest request) {
        User existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("用户不存在");
        }
        validateRegion(request.getRole(), request.getRegionCode());
        User user = new User();
        user.setId(id);
        user.setRealName(request.getRealName());
        user.setPhone(request.getPhone());
        user.setGender(request.getGender());
        user.setAvatarUrl(request.getAvatarUrl());
        user.setRole(request.getRole());
        user.setRegionCode(normalizeRegion(request.getRegionCode()));
        user.setHospitalId(request.getHospitalId());
        user.setDepartmentId(request.getDepartmentId());
        user.setTeamId(request.getTeamId());
        user.setEmployeeNo(request.getEmployeeNo());
        user.setRemark(request.getRemark());
        if (StringUtils.hasText(request.getPassword())) {
            user.setPassword(PasswordUtil.encode(request.getPassword()));
        }
        user.setUpdateTime(LocalDateTime.now());
        updateById(user);
        // 不再是区域经理时把管辖区域清掉，避免残留配置影响后续统计
        if (request.getRole() != null && request.getRole() != 5) {
            lambdaUpdate().eq(User::getId, id).set(User::getRegionCode, null).update();
        }
    }

    /**
     * 区域经理必须配管辖区域，且该区域下得有医院——
     * 配个空区域会导致经理登录后一条数据都看不到，事后很难排查。
     */
    private void validateRegion(Integer role, String regionCode) {
        if (role == null || role != 5) {
            return;
        }
        if (!StringUtils.hasText(regionCode)) {
            throw new RuntimeException("区域经理必须指定管辖区域编码");
        }
        String code = regionCode.trim();
        if (!code.matches("(\\d{2}|\\d{4}|\\d{6})")) {
            throw new RuntimeException("区域编码须为 2 位（省）/ 4 位（市）/ 6 位（区县）行政区划码");
        }
        long hospitals = hospitalMapper.selectCount(new LambdaQueryWrapper<Hospital>()
                .apply("LEFT(region_code, {0}) = {1}", code.length(), code));
        if (hospitals == 0) {
            throw new RuntimeException("区域 " + code + " 下没有医院，请先维护医院所属区域");
        }
    }

    private String normalizeRegion(String regionCode) {
        return StringUtils.hasText(regionCode) ? regionCode.trim() : null;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer accountStatus) {
        User existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("用户不存在");
        }
        if (accountStatus == null || accountStatus < 0 || accountStatus > 2) {
            throw new RuntimeException("状态值不合法");
        }
        if (accountStatus == 2) {
            throw new RuntimeException("离职请使用离职处理接口，以便转移名下患者");
        }
        User user = new User();
        user.setId(id);
        user.setAccountStatus(accountStatus);
        user.setUpdateTime(LocalDateTime.now());
        updateById(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id, String newPassword) {
        User existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("用户不存在");
        }
        if (!StringUtils.hasText(newPassword) || newPassword.length() < 6) {
            throw new RuntimeException("新密码长度不能少于 6 位");
        }
        User user = new User();
        user.setId(id);
        user.setPassword(PasswordUtil.encode(newPassword));
        user.setUpdateTime(LocalDateTime.now());
        updateById(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int resign(Long id, ResignRequest request) {
        User user = getById(id);
        if (user == null) {
            throw new RuntimeException("用户不存在");
        }
        if (user.getAccountStatus() != null && user.getAccountStatus() == 2) {
            throw new RuntimeException("该账号已是离职状态");
        }
        Long transferTo = request == null ? null : request.getTransferToUserId();
        if (transferTo != null) {
            if (transferTo.equals(id)) {
                throw new RuntimeException("不能转移给自己");
            }
            User target = getById(transferTo);
            if (target == null) {
                throw new RuntimeException("接收人不存在");
            }
            if (target.getAccountStatus() != null && target.getAccountStatus() != 1) {
                throw new RuntimeException("接收人账号状态异常，无法接收患者");
            }
        }

        // 查名下患者（按角色维度）
        LambdaQueryWrapper<Patient> patientWrapper = new LambdaQueryWrapper<>();
        if (user.getRole() != null && user.getRole() == ROLE_DOCTOR) {
            patientWrapper.eq(Patient::getCurrentDoctorId, id);
        } else {
            patientWrapper.eq(Patient::getCurrentConsultantId, id);
        }
        List<Patient> patients = patientMapper.selectList(patientWrapper);

        String reason = request == null || !StringUtils.hasText(request.getReason())
                ? "员工离职，患者转移" : request.getReason();

        for (Patient patient : patients) {
            // 归属变更审计
            PatientDoctor record = new PatientDoctor();
            record.setPatientId(patient.getId());
            record.setBeforeUserId(id);
            record.setAfterUserId(transferTo);
            record.setChangeType(2);
            record.setChangeReason(reason);
            record.setOperatorId(UserContext.getUserId());
            record.setCreateTime(LocalDateTime.now());
            patientDoctorMapper.insert(record);

            // 更新归属
            Patient upd = new Patient();
            upd.setId(patient.getId());
            if (user.getRole() != null && user.getRole() == ROLE_DOCTOR) {
                upd.setCurrentDoctorId(transferTo);
                if (transferTo != null) {
                    upd.setCurrentConsultantId(patient.getCurrentConsultantId());
                }
            } else {
                upd.setCurrentConsultantId(transferTo);
            }
            // 收归公司
            if (transferTo == null) {
                upd.setBelongStatus(1);
            }
            upd.setUpdateTime(LocalDateTime.now());
            patientMapper.updateById(upd);
        }

        // 锁定账号
        User upd = new User();
        upd.setId(id);
        upd.setAccountStatus(2);
        upd.setUpdateTime(LocalDateTime.now());
        updateById(upd);

        writeLog(id, "user_resign",
                String.format("离职处理：转移患者 %d 个，接收人 %s", patients.size(),
                        transferTo == null ? "公司" : String.valueOf(transferTo)));

        log.info("离职转移完成: userId={}, patients={}, transferTo={}", id, patients.size(), transferTo);
        return patients.size();
    }

    // ==================== 私有方法 ====================

    private List<AdminUserVO> toVOList(List<User> users) {
        if (users == null || users.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> hospitalIds = users.stream().map(User::getHospitalId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> hospitalNameMap = hospitalIds.isEmpty() ? Collections.emptyMap()
                : hospitalMapper.selectBatchIds(hospitalIds).stream()
                        .filter(h -> h.getHospitalName() != null)
                        .collect(Collectors.toMap(Hospital::getId, Hospital::getHospitalName, (a, b) -> a));

        return users.stream().map(u -> {
            AdminUserVO vo = new AdminUserVO();
            vo.setId(u.getId());
            vo.setUsername(u.getUsername());
            vo.setRealName(u.getRealName());
            vo.setPhone(MaskUtil.maskPhone(u.getPhone()));
            vo.setGender(u.getGender());
            vo.setAvatarUrl(u.getAvatarUrl());
            vo.setRole(u.getRole());
            vo.setRegionCode(u.getRegionCode());
            vo.setHospitalId(u.getHospitalId());
            vo.setHospitalName(hospitalNameMap.get(u.getHospitalId()));
            vo.setDepartmentId(u.getDepartmentId());
            vo.setTeamId(u.getTeamId());
            vo.setEmployeeNo(u.getEmployeeNo());
            vo.setAccountStatus(u.getAccountStatus());
            vo.setLastLoginTime(u.getLastLoginTime());
            vo.setRemark(u.getRemark());
            vo.setCreateTime(u.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }

    private void writeLog(Long targetId, String operationType, String description) {
        try {
            OperationLog entity = new OperationLog();
            entity.setUserId(UserContext.getUserId());
            entity.setRoleType(UserContext.getRole());
            entity.setModule("user_admin");
            entity.setOperationType(operationType);
            entity.setTargetId(targetId);
            entity.setOperationDescription(description);
            entity.setStatus(1);
            entity.setCreateTime(LocalDateTime.now());
            operationLogMapper.insert(entity);
        } catch (Exception e) {
            log.warn("写操作日志失败", e);
        }
    }
}
