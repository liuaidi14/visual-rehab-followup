package backend.service.impl;

import backend.common.BizException;
import backend.common.UserContext;
import backend.dto.MedicalRecordQueryRequest;
import backend.dto.MedicalRecordSaveRequest;
import backend.dto.MedicalRecordVO;
import backend.dto.PageResult;
import backend.entity.MedicalRecord;
import backend.entity.Patient;
import backend.service.RegionScopeResolver;
import backend.entity.User;
import backend.mapper.MedicalRecordMapper;
import backend.mapper.PatientMapper;
import backend.mapper.UserMapper;
import backend.service.MedicalRecordService;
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

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MedicalRecordServiceImpl extends ServiceImpl<MedicalRecordMapper, MedicalRecord> implements MedicalRecordService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final int ROLE_PATIENT = 1;
    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;
    private static final int ROLE_REGION_MANAGER = 5;

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private RegionScopeResolver regionScopeResolver;

    @Autowired
    private UserMapper userMapper;

    @Override
    public PageResult<MedicalRecordVO> pageQuery(MedicalRecordQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<MedicalRecord> wrapper = new LambdaQueryWrapper<>();

        // 数据权限
        List<Long> visiblePatientIds = visiblePatientIds();
        if (visiblePatientIds != null) {
            if (visiblePatientIds.isEmpty()) {
                return PageResult.of(pageNum, pageSize, 0L, Collections.emptyList());
            }
            wrapper.in(MedicalRecord::getPatientId, visiblePatientIds);
        }

        if (request.getPatientId() != null) {
            wrapper.eq(MedicalRecord::getPatientId, request.getPatientId());
        }
        if (StringUtils.hasText(request.getKeyword())) {
            String kw = request.getKeyword().trim();
            List<Long> matched = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                            .like(Patient::getRealName, kw).select(Patient::getId))
                    .stream().map(Patient::getId).collect(Collectors.toList());
            if (matched.isEmpty()) {
                wrapper.like(MedicalRecord::getDiagnosis, kw);
            } else {
                wrapper.and(w -> w.in(MedicalRecord::getPatientId, matched)
                        .or().like(MedicalRecord::getDiagnosis, kw));
            }
        }
        if (request.getStatus() != null) {
            wrapper.eq(MedicalRecord::getStatus, request.getStatus());
        }
        if (request.getStartDate() != null) {
            wrapper.ge(MedicalRecord::getVisitDate, request.getStartDate().atStartOfDay());
        }
        if (request.getEndDate() != null) {
            wrapper.lt(MedicalRecord::getVisitDate, request.getEndDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc(MedicalRecord::getVisitDate);

        PageHelper.startPage(pageNum, pageSize);
        List<MedicalRecord> records = list(wrapper);
        PageInfo<MedicalRecord> pageInfo = new PageInfo<>(records);

        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(records));
    }

    @Override
    public MedicalRecordVO getDetail(Long id) {
        MedicalRecord record = getById(id);
        if (record == null) {
            throw new RuntimeException("病历不存在");
        }
        Patient patient = patientMapper.selectById(record.getPatientId());
        checkPatientPermission(patient);
        return toVOList(Collections.singletonList(record)).get(0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(MedicalRecordSaveRequest request) {
        if (request.getPatientId() == null) {
            throw new RuntimeException("请选择患者");
        }
        Patient patient = patientMapper.selectById(request.getPatientId());
        if (patient == null) {
            throw new RuntimeException("患者不存在");
        }
        checkPatientPermission(patient);

        MedicalRecord record = new MedicalRecord();
        record.setPatientId(patient.getId());
        Integer role = UserContext.getRole();
        record.setDoctorId(role != null && role == ROLE_DOCTOR
                ? UserContext.getUserId() : patient.getCurrentDoctorId());
        record.setVisitDate(request.getVisitDate() == null ? LocalDateTime.now() : request.getVisitDate());
        record.setDiagnosis(request.getDiagnosis());
        record.setPrescription(request.getPrescription());
        record.setVisualAcuityLeft(request.getVisualAcuityLeft());
        record.setVisualAcuityRight(request.getVisualAcuityRight());
        record.setIntraocularPressure(request.getIntraocularPressure());
        record.setImageUrls(writeJson(request.getImageUrls()));
        record.setRecordType(request.getRecordType());
        record.setNotes(request.getNotes());
        record.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        record.setDeleted(0);
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        save(record);
        return record.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, MedicalRecordSaveRequest request) {
        MedicalRecord existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("病历不存在");
        }
        Patient patient = patientMapper.selectById(existing.getPatientId());
        checkPatientPermission(patient);

        MedicalRecord record = new MedicalRecord();
        record.setId(id);
        record.setVisitDate(request.getVisitDate());
        record.setDiagnosis(request.getDiagnosis());
        record.setPrescription(request.getPrescription());
        record.setVisualAcuityLeft(request.getVisualAcuityLeft());
        record.setVisualAcuityRight(request.getVisualAcuityRight());
        record.setIntraocularPressure(request.getIntraocularPressure());
        record.setImageUrls(writeJson(request.getImageUrls()));
        record.setRecordType(request.getRecordType());
        record.setNotes(request.getNotes());
        record.setStatus(request.getStatus());
        record.setUpdateTime(LocalDateTime.now());
        updateById(record);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        MedicalRecord existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("病历不存在");
        }
        Patient patient = patientMapper.selectById(existing.getPatientId());
        checkPatientPermission(patient);
        removeById(id);
    }

    // ==================== 私有方法 ====================

    /**
     * 当前登录人可见的患者ID集合；null 表示不限制（管理员）
     */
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
        throw BizException.forbidden("无权访问该患者病历");
    }

    private String writeJson(List<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return "[]";
        }
        try {
            return MAPPER.writeValueAsString(urls);
        } catch (Exception e) {
            throw new RuntimeException("附件地址格式错误");
        }
    }

    private List<String> readJson(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("解析附件JSON失败: {}", json);
            return Collections.emptyList();
        }
    }

    private List<MedicalRecordVO> toVOList(List<MedicalRecord> records) {
        if (records == null || records.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> patientIds = records.stream().map(MedicalRecord::getPatientId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Patient> patientMap = patientIds.isEmpty() ? Collections.emptyMap()
                : patientMapper.selectBatchIds(patientIds).stream()
                        .collect(Collectors.toMap(Patient::getId, p -> p, (a, b) -> a));

        List<Long> doctorIds = records.stream().map(MedicalRecord::getDoctorId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> doctorNameMap = doctorIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(doctorIds).stream()
                        .filter(u -> u.getRealName() != null)
                        .collect(Collectors.toMap(User::getId, User::getRealName, (a, b) -> a));

        return records.stream().map(r -> {
            MedicalRecordVO vo = new MedicalRecordVO();
            vo.setId(r.getId());
            vo.setPatientId(r.getPatientId());
            Patient patient = patientMap.get(r.getPatientId());
            if (patient != null) {
                vo.setPatientName(patient.getRealName());
            }
            vo.setDoctorId(r.getDoctorId());
            vo.setDoctorName(doctorNameMap.get(r.getDoctorId()));
            vo.setVisitDate(r.getVisitDate());
            vo.setDiagnosis(r.getDiagnosis());
            vo.setPrescription(r.getPrescription());
            vo.setVisualAcuityLeft(r.getVisualAcuityLeft());
            vo.setVisualAcuityRight(r.getVisualAcuityRight());
            vo.setIntraocularPressure(r.getIntraocularPressure());
            vo.setImageUrls(readJson(r.getImageUrls()));
            vo.setRecordType(r.getRecordType());
            vo.setNotes(r.getNotes());
            vo.setStatus(r.getStatus());
            vo.setCreateTime(r.getCreateTime());
            vo.setUpdateTime(r.getUpdateTime());
            return vo;
        }).collect(Collectors.toList());
    }
}
