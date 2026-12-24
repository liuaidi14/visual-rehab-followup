package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.AlertHandleRequest;
import backend.dto.AlertQueryRequest;
import backend.dto.AlertRecordVO;
import backend.dto.PageResult;
import backend.service.AlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Slf4j
@Tag(name = "预警提醒")
@RestController
@RequireRole({2, 3, 4, 5}) // 5=区域经理，只读
@RequestMapping("/alert")
public class AlertController {

    @Autowired
    private AlertService alertService;

    @Operation(summary = "分页查询预警（按角色隔离）")
    @GetMapping("/page")
    public Result<PageResult<AlertRecordVO>> page(AlertQueryRequest request) {
        return Result.success(alertService.pageQuery(request));
    }

    @Operation(summary = "未处理预警数量（首页小红点）")
    @GetMapping("/unhandled-count")
    public Result<Long> unhandledCount() {
        return Result.success(alertService.unhandledCount());
    }

    @Operation(summary = "处理预警")
    @RequireRole({2, 3, 4})
    @PutMapping("/{id}/handle")
    public Result<String> handle(@PathVariable Long id, @RequestBody(required = false) AlertHandleRequest request) {
        alertService.handle(id,
                request == null ? null : request.getHandleRemark(),
                request == null ? null : request.getHandleResult());
        return Result.success("已处理");
    }

    @Operation(summary = "手动触发预警扫描（管理员）")
    @RequireRole({4})
    @PostMapping("/scan")
    public Result<Map<String, Object>> scan() {
        log.info("手动触发预警扫描");
        return Result.success(alertService.scanAll());
    }

    @Operation(summary = "预警干预效果统计（仅管理员；近30天处置组 vs 未处置组、规则/等级分布、风险分层）")
    @RequireRole({4})
    @GetMapping("/effect-stats")
    public Result<Map<String, Object>> effectStats() {
        return Result.success(alertService.effectStats());
    }
}
