package backend.service;

import backend.dto.PageResult;
import backend.dto.PatientQueryRequest;
import backend.dto.PatientSaveRequest;
import backend.dto.PatientVO;
import backend.entity.Patient;
import com.baomidou.mybatisplus.extension.service.IService;

public interface PatientService extends IService<Patient> {

    /** 分页查询（按当前登录人角色做数据隔离） */
    PageResult<PatientVO> pageQuery(PatientQueryRequest request);

    /** 患者详情（脱敏） */
    PatientVO getDetail(Long id);

    /** 新增患者 */
    Long create(PatientSaveRequest request);

    /** 编辑患者 */
    void update(Long id, PatientSaveRequest request);

    /** 逻辑删除 */
    void delete(Long id);

    /** 结案（康复目标达成/转诊/放弃治疗），会留痕并终止随访计划 */
    void close(Long id, String reason);

    /** 撤销结案，回到在管状态 */
    void reopen(Long id);

    /** 查看完整手机号（记操作日志） */
    String viewFullPhone(Long id);
}
