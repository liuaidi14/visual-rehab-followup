package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.PageResult;
import backend.dto.PatientQueryRequest;
import backend.dto.PatientSaveRequest;
import backend.dto.PatientVO;
import backend.service.PatientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@Tag(name = "患者档案")
@RestController
@RequireRole({2, 3, 4, 5}) // 5=区域经理，只读
@RequestMapping("/patient")
public class PatientController {

    @Autowired
    private PatientService patientService;

    @Operation(summary = "分页查询患者（自动按角色做数据隔离）")
    @GetMapping("/page")
    public Result<PageResult<PatientVO>> page(PatientQueryRequest request) {
        return Result.success(patientService.pageQuery(request));
    }

    @Operation(summary = "患者详情")
    @GetMapping("/{id}")
    public Result<PatientVO> detail(@PathVariable Long id) {
        return Result.success(patientService.getDetail(id));
    }

    @Operation(summary = "新增患者")
    @RequireRole({2, 3, 4})
    @PostMapping
    public Result<Long> create(@RequestBody PatientSaveRequest request) {
        return Result.success(patientService.create(request));
    }

    @Operation(summary = "编辑患者")
    @RequireRole({2, 3, 4})
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody PatientSaveRequest request) {
        patientService.update(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "删除患者（逻辑删除）")
    @RequireRole({4})
    @DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        patientService.delete(id);
        return Result.success("删除成功");
    }

    @Operation(summary = "患者结案（记录结案原因，终止随访计划）")
    @RequireRole({2, 3, 4})
    @PostMapping("/{id}/close")
    public Result<String> close(@PathVariable Long id, @RequestBody(required = false) java.util.Map<String, String> body) {
        String reason = body == null ? null : body.get("reason");
        patientService.close(id, reason);
        return Result.success("已结案");
    }

    @Operation(summary = "撤销结案")
    @RequireRole({2, 3, 4})
    @PostMapping("/{id}/reopen")
    public Result<String> reopen(@PathVariable Long id) {
        patientService.reopen(id);
        return Result.success("已恢复在管");
    }

    @Operation(summary = "查看完整手机号（会记录操作日志）")
    @RequireRole({2, 3, 4})
    @GetMapping("/{id}/phone")
    public Result<String> fullPhone(@PathVariable Long id) {
        log.info("查看完整手机号, patientId={}, userId={}", id, backend.common.UserContext.getUserId());
        return Result.success(patientService.viewFullPhone(id));
    }
}
