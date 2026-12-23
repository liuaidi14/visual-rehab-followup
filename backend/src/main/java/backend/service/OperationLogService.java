package backend.service;

import backend.dto.OperationLogQueryRequest;
import backend.dto.OperationLogVO;
import backend.dto.PageResult;
import backend.entity.OperationLog;
import com.baomidou.mybatisplus.extension.service.IService;

public interface OperationLogService extends IService<OperationLog> {

    /** 分页查询操作日志（管理端审计） */
    PageResult<OperationLogVO> pageQuery(OperationLogQueryRequest request);

    /** 记录一条操作日志（失败不阻断主流程） */
    void record(String module, String operationType, Long targetId, String description);
}
