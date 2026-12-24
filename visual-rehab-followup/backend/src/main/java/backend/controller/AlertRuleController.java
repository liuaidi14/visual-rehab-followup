package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.AlertRuleUpdateRequest;
import backend.entity.AlertRule;
import backend.service.AlertRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 预警规则管理（管理员）：阈值、权重、依据说明可维护
 */
@Tag(name = "预警规则")
@RestController
@RequestMapping("/alert/rule")
@RequireRole({4})
public class AlertRuleController {

    @Autowired
    private AlertRuleService alertRuleService;

    @Operation(summary = "规则列表（含参数与依据）")
    @GetMapping("/list")
    public Result<List<AlertRule>> list() {
        return Result.success(alertRuleService.list());
    }

    @Operation(summary = "修改规则参数/依据/启停")
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody AlertRuleUpdateRequest request) {
        alertRuleService.update(id, request);
        return Result.success("已保存");
    }
}
