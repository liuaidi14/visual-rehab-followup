package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.common.UserContext;
import backend.dto.WorkbenchSummaryVO;
import backend.dto.WorkbenchTodoVO;
import backend.service.WorkbenchService;
import backend.ws.WsSessionRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 顾问 / 医生工作台
 */
@Tag(name = "工作台")
@RestController
@RequestMapping("/workbench")
@RequireRole({2, 3, 4})
public class WorkbenchController {

    @Autowired
    private WorkbenchService workbenchService;

    @Autowired
    private WsSessionRegistry wsSessionRegistry;

    @Operation(summary = "待办聚合", description = "合并未处理预警、AI 转人工待跟进、逾期/今日随访计划，按紧急程度排序")
    @GetMapping("/todo")
    public Result<WorkbenchTodoVO> todo(
            @Parameter(description = "可选过滤：ALERT / AI_TRANSFER / FOLLOWUP")
            @RequestParam(required = false) String type) {
        return Result.success(workbenchService.todo(type));
    }

    @Operation(summary = "首页数字概览")
    @GetMapping("/summary")
    public Result<WorkbenchSummaryVO> summary() {
        return Result.success(workbenchService.summary());
    }

    @Operation(summary = "推送连接状态", description = "查看当前 WebSocket 在线人数与连接数，用于排查“为什么收不到实时提醒”")
    @GetMapping("/ws/online")
    public Result<Map<String, Object>> wsOnline() {
        Map<String, Object> stat = wsSessionRegistry.stats();
        stat.put("currentUserId", UserContext.getUserId());
        stat.put("currentUserOnline", wsSessionRegistry.isOnline(UserContext.getUserId()));
        return Result.success(stat);
    }
}
