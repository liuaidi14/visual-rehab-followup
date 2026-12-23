package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.ScaleSaveRequest;
import backend.dto.ScaleVO;
import backend.service.ScaleService;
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

@Tag(name = "量表定义")
@RestController
@RequestMapping("/scale")
public class ScaleController {

    @Autowired
    private ScaleService scaleService;

    @Operation(summary = "量表列表（可按类型/启用状态过滤）")
    @GetMapping("/list")
    public Result<List<ScaleVO>> list(@RequestParam(required = false) Integer scaleType,
                                        @RequestParam(required = false) Boolean onlyEnabled) {
        return Result.success(scaleService.listScales(scaleType, onlyEnabled));
    }

    @Operation(summary = "新增量表（管理员）")
    @RequireRole({4})
    @PostMapping
    public Result<Long> create(@RequestBody ScaleSaveRequest request) {
        return Result.success(scaleService.createScale(request));
    }

    @Operation(summary = "编辑量表（管理员）")
    @RequireRole({4})
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody ScaleSaveRequest request) {
        scaleService.updateScale(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "删除量表（管理员）")
    @RequireRole({4})
    @DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        scaleService.deleteScale(id);
        return Result.success("删除成功");
    }
}
