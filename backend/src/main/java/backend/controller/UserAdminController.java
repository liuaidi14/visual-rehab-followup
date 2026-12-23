package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.AdminUserQueryRequest;
import backend.dto.AdminUserSaveRequest;
import backend.dto.AdminUserVO;
import backend.dto.PageResult;
import backend.dto.ResignRequest;
import backend.service.UserAdminService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@Tag(name = "管理端-账号管理")
@RequireRole({4})
@RestController
@RequestMapping("/admin/user")
public class UserAdminController {

    @Autowired
    private UserAdminService userAdminService;

    @Operation(summary = "账号分页查询")
    @GetMapping("/page")
    public Result<PageResult<AdminUserVO>> page(AdminUserQueryRequest request) {
        return Result.success(userAdminService.pageQuery(request));
    }

    @Operation(summary = "账号详情")
    @GetMapping("/{id}")
    public Result<AdminUserVO> detail(@PathVariable Long id) {
        return Result.success(userAdminService.detail(id));
    }

    @Operation(summary = "新增账号")
    @PostMapping
    public Result<Long> create(@RequestBody AdminUserSaveRequest request) {
        return Result.success(userAdminService.create(request));
    }

    @Operation(summary = "编辑账号（password 留空表示不改密码）")
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody AdminUserSaveRequest request) {
        userAdminService.update(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "启用/禁用账号（离职请用离职接口）")
    @PutMapping("/{id}/status")
    public Result<String> updateStatus(@PathVariable Long id, @RequestParam Integer accountStatus) {
        userAdminService.updateStatus(id, accountStatus);
        return Result.success("状态已更新");
    }

    @Operation(summary = "重置密码")
    @PutMapping("/{id}/reset-password")
    public Result<String> resetPassword(@PathVariable Long id, @RequestParam String newPassword) {
        userAdminService.resetPassword(id, newPassword);
        return Result.success("密码已重置");
    }

    @Operation(summary = "离职处理（锁定账号 + 名下患者转移）")
    @PutMapping("/{id}/resign")
    public Result<String> resign(@PathVariable Long id, @RequestBody(required = false) ResignRequest request) {
        int count = userAdminService.resign(id, request);
        return Result.success("离职处理完成，已转移患者 " + count + " 个");
    }
}
