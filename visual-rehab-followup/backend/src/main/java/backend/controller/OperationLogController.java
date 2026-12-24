package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.OperationLogQueryRequest;
import backend.dto.OperationLogVO;
import backend.dto.PageResult;
import backend.service.OperationLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作日志（防飞单审计：谁在什么时间、用哪台设备、看了/导出了什么）
 */
@Tag(name = "操作日志")
@RestController
@RequireRole({4})
@RequestMapping("/operation-log")
public class OperationLogController {

    @Autowired
    private OperationLogService operationLogService;

    @Operation(summary = "分页查询操作日志")
    @GetMapping("/page")
    public Result<PageResult<OperationLogVO>> page(OperationLogQueryRequest request) {
        return Result.success(operationLogService.pageQuery(request));
    }
}
