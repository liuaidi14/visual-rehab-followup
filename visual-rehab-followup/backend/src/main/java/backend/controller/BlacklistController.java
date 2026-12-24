package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.BlacklistQueryRequest;
import backend.dto.BlacklistSaveRequest;
import backend.dto.BlacklistVO;
import backend.dto.PageResult;
import backend.service.BlacklistService;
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
@Tag(name = "飞单黑名单")
@RequireRole({4})
@RestController
@RequestMapping("/blacklist")
public class BlacklistController {

    @Autowired
    private BlacklistService blacklistService;

    @Operation(summary = "黑名单分页查询")
    @GetMapping("/page")
    public Result<PageResult<BlacklistVO>> page(BlacklistQueryRequest request) {
        return Result.success(blacklistService.pageQuery(request));
    }

    @Operation(summary = "加入黑名单")
    @PostMapping
    public Result<Long> create(@RequestBody BlacklistSaveRequest request) {
        return Result.success(blacklistService.create(request));
    }

    @Operation(summary = "解除黑名单")
    @PutMapping("/{id}/release")
    public Result<String> release(@PathVariable Long id) {
        blacklistService.release(id);
        return Result.success("已解除");
    }

    @Operation(summary = "删除黑名单记录")
    @DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        blacklistService.delete(id);
        return Result.success("删除成功");
    }
}
