package backend.service.impl;

import backend.dto.HospitalSaveRequest;
import backend.dto.HospitalVO;
import backend.dto.PageResult;
import backend.entity.Hospital;
import backend.entity.Patient;
import backend.mapper.HospitalMapper;
import backend.mapper.PatientMapper;
import backend.service.HospitalService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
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

@Service
public class HospitalServiceImpl extends ServiceImpl<HospitalMapper, Hospital> implements HospitalService {

    @Autowired
    private PatientMapper patientMapper;

    @Override
    public PageResult<HospitalVO> pageQuery(Integer pageNum, Integer pageSize, String keyword, Integer status) {
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 100);

        LambdaQueryWrapper<Hospital> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            wrapper.like(Hospital::getHospitalName, keyword.trim());
        }
        if (status != null) {
            wrapper.eq(Hospital::getStatus, status);
        }
        wrapper.orderByDesc(Hospital::getCreateTime);

        PageHelper.startPage(pn, ps);
        List<Hospital> list = list(wrapper);
        PageInfo<Hospital> pageInfo = new PageInfo<>(list);
        return PageResult.of(pn, ps, pageInfo.getTotal(), toVOList(list));
    }

    @Override
    public List<HospitalVO> listEnabled() {
        List<Hospital> list = list(new LambdaQueryWrapper<Hospital>()
                .eq(Hospital::getStatus, 1)
                .orderByAsc(Hospital::getId));
        return toVOList(list);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(HospitalSaveRequest request) {
        if (!StringUtils.hasText(request.getHospitalName())) {
            throw new RuntimeException("医院名称不能为空");
        }
        long exists = count(new LambdaQueryWrapper<Hospital>()
                .eq(Hospital::getHospitalName, request.getHospitalName().trim()));
        if (exists > 0) {
            throw new RuntimeException("该医院已存在");
        }
        Hospital hospital = new Hospital();
        hospital.setHospitalName(request.getHospitalName().trim());
        hospital.setRegionCode(request.getRegionCode());
        hospital.setAddress(request.getAddress());
        hospital.setContactName(request.getContactName());
        hospital.setContactPhone(request.getContactPhone());
        hospital.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        hospital.setDeleted(0);
        hospital.setCreateTime(LocalDateTime.now());
        hospital.setUpdateTime(LocalDateTime.now());
        save(hospital);
        return hospital.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, HospitalSaveRequest request) {
        Hospital existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("医院不存在");
        }
        Hospital hospital = new Hospital();
        hospital.setId(id);
        hospital.setHospitalName(request.getHospitalName());
        hospital.setRegionCode(request.getRegionCode());
        hospital.setAddress(request.getAddress());
        hospital.setContactName(request.getContactName());
        hospital.setContactPhone(request.getContactPhone());
        hospital.setStatus(request.getStatus());
        hospital.setUpdateTime(LocalDateTime.now());
        updateById(hospital);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Hospital existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("医院不存在");
        }
        long patients = patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .eq(Patient::getHospitalId, id));
        if (patients > 0) {
            throw new RuntimeException("该医院下还有 " + patients + " 位患者，无法删除");
        }
        removeById(id);
    }

    // ==================== 私有方法 ====================

    private List<HospitalVO> toVOList(List<Hospital> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> ids = list.stream().map(Hospital::getId).collect(Collectors.toList());
        // 统计各医院患者数
        Map<Long, Long> countMap = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                        .in(Patient::getHospitalId, ids)
                        .select(Patient::getId, Patient::getHospitalId))
                .stream()
                .filter(p -> p.getHospitalId() != null)
                .collect(Collectors.groupingBy(Patient::getHospitalId, Collectors.counting()));

        return list.stream().map(h -> {
            HospitalVO vo = new HospitalVO();
            vo.setId(h.getId());
            vo.setHospitalName(h.getHospitalName());
            vo.setRegionCode(h.getRegionCode());
            vo.setAddress(h.getAddress());
            vo.setContactName(h.getContactName());
            vo.setContactPhone(h.getContactPhone());
            vo.setStatus(h.getStatus());
            vo.setPatientCount(countMap.getOrDefault(h.getId(), 0L));
            vo.setCreateTime(h.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }
}
