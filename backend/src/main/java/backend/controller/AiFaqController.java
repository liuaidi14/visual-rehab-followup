package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.AiFaqQueryRequest;
import backend.dto.AiFaqSaveRequest;
import backend.dto.AiFaqVO;
import backend.dto.PageResult;
import backend.service.AiFaqService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 知识库管理（后台运营）
 */
@Tag(name = "AI 知识库")
@RestController
@RequestMapping("/ai/faq")
@RequireRole({4})
public class AiFaqController {

    @Autowired
    private AiFaqService aiFaqService;

    @Operation(summary = "知识库分页查询（管理员）")
    @GetMapping("/page")
    public Result<PageResult<AiFaqVO>> page(AiFaqQueryRequest request) {
        return Result.success(aiFaqService.page(request));
    }

    @Operation(summary = "知识库详情（管理员）")
    @GetMapping("/{id}")
    public Result<AiFaqVO> detail(@Parameter(description = "条目 ID") @PathVariable Long id) {
        return Result.success(aiFaqService.getDetail(id));
    }

    @Operation(summary = "新增知识库条目（管理员）")
    @PostMapping
    public Result<Long> create(@RequestBody AiFaqSaveRequest request) {
        return Result.success(aiFaqService.create(request));
    }

    @Operation(summary = "编辑知识库条目（管理员）")
    @PutMapping("/{id}")
    public Result<String> update(@Parameter(description = "条目 ID") @PathVariable Long id,
                                 @RequestBody AiFaqSaveRequest request) {
        aiFaqService.update(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "删除知识库条目（管理员）")
    @DeleteMapping("/{id}")
    public Result<String> delete(@Parameter(description = "条目 ID") @PathVariable Long id) {
        aiFaqService.delete(id);
        return Result.success("删除成功");
    }
}
