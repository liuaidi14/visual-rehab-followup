package backend.service;

import backend.dto.MedicalRecordQueryRequest;
import backend.dto.MedicalRecordSaveRequest;
import backend.dto.MedicalRecordVO;
import backend.dto.PageResult;
import backend.entity.MedicalRecord;
import com.baomidou.mybatisplus.extension.service.IService;

public interface MedicalRecordService extends IService<MedicalRecord> {

    PageResult<MedicalRecordVO> pageQuery(MedicalRecordQueryRequest request);

    MedicalRecordVO getDetail(Long id);

    Long create(MedicalRecordSaveRequest request);

    void update(Long id, MedicalRecordSaveRequest request);

    void delete(Long id);
}
