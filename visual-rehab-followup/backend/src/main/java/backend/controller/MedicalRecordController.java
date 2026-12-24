package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.MedicalRecordQueryRequest;
import backend.dto.MedicalRecordSaveRequest;
import backend.dto.MedicalRecordVO;
import backend.dto.PageResult;
import backend.service.MedicalRecordService;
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
@Tag(name = "病历管理")
@RestController
@RequireRole({2, 3, 4, 5}) // 5=区域经理，只读
@RequestMapping("/medical-record")
public class MedicalRecordController {

    @Autowired
    private MedicalRecordService medicalRecordService;

    @Operation(summary = "分页查询病历（按角色隔离）")
    @GetMapping("/page")
    public Result<PageResult<MedicalRecordVO>> page(MedicalRecordQueryRequest request) {
        return Result.success(medicalRecordService.pageQuery(request));
    }

    @Operation(summary = "病历详情（含附件地址列表）")
    @GetMapping("/{id}")
    public Result<MedicalRecordVO> detail(@PathVariable Long id) {
        return Result.success(medicalRecordService.getDetail(id));
    }

    @Operation(summary = "新增病历（附件先调 /file/upload 获取地址）")
    @RequireRole({2, 3, 4})
    @PostMapping
    public Result<Long> create(@RequestBody MedicalRecordSaveRequest request) {
        return Result.success(medicalRecordService.create(request));
    }

    @Operation(summary = "编辑病历")
    @RequireRole({2, 3, 4})
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody MedicalRecordSaveRequest request) {
        medicalRecordService.update(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "删除病历")
    @RequireRole({4})
    @DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        medicalRecordService.delete(id);
        return Result.success("删除成功");
    }
}
