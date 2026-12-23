package backend.service;

import backend.dto.HospitalSaveRequest;
import backend.dto.HospitalVO;
import backend.dto.PageResult;
import backend.entity.Hospital;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

public interface HospitalService extends IService<Hospital> {

    PageResult<HospitalVO> pageQuery(Integer pageNum, Integer pageSize, String keyword, Integer status);

    /** 下拉选项：启用中的医院 */
    List<HospitalVO> listEnabled();

    Long create(HospitalSaveRequest request);

    void update(Long id, HospitalSaveRequest request);

    void delete(Long id);
}
