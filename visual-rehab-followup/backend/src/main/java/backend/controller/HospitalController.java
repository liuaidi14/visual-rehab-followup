package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.HospitalSaveRequest;
import backend.dto.HospitalVO;
import backend.dto.PageResult;
import backend.service.HospitalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "管理端-医院管理")
@RestController
@RequestMapping("/admin/hospital")
public class HospitalController {

    @Autowired
    private HospitalService hospitalService;

    @Operation(summary = "医院分页查询")
    @RequireRole({4})
    @GetMapping("/page")
    public Result<PageResult<HospitalVO>> page(@RequestParam(defaultValue = "1") Integer pageNum,
                                                 @RequestParam(defaultValue = "10") Integer pageSize,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) Integer status) {
        return Result.success(hospitalService.pageQuery(pageNum, pageSize, keyword, status));
    }

    @Operation(summary = "启用中的医院列表（下拉选项）")
    @GetMapping("/list")
    public Result<List<HospitalVO>> list() {
        return Result.success(hospitalService.listEnabled());
    }

    @Operation(summary = "新增医院")
    @RequireRole({4})
    @PostMapping
    public Result<Long> create(@RequestBody HospitalSaveRequest request) {
        return Result.success(hospitalService.create(request));
    }

    @Operation(summary = "编辑医院")
    @RequireRole({4})
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody HospitalSaveRequest request) {
        hospitalService.update(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "删除医院（有患者时禁止删除）")
    @RequireRole({4})
    @DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        hospitalService.delete(id);
        return Result.success("删除成功");
    }
}
