package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.PageResult;
import backend.dto.ScheduleQueryRequest;
import backend.dto.ScheduleSaveRequest;
import backend.dto.ScheduleVO;
import backend.service.ScheduleService;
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

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Tag(name = "管理端-排班管理")
@RestController
@RequestMapping("/admin/schedule")
public class ScheduleController {

    @Autowired
    private ScheduleService scheduleService;

    @Operation(summary = "排班分页查询")
    @RequireRole({3, 4})
    @GetMapping("/page")
    public Result<PageResult<ScheduleVO>> page(ScheduleQueryRequest request) {
        return Result.success(scheduleService.pageQuery(request));
    }

    @Operation(summary = "排班日历（按月，格式 2026-10）")
    @RequireRole({3, 4})
    @GetMapping("/calendar")
    public Result<List<ScheduleVO>> calendar(@RequestParam(required = false) Long userId,
                                               @RequestParam String month) {
        YearMonth ym = YearMonth.parse(month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        return Result.success(scheduleService.listByRange(userId, start, end));
    }

    @Operation(summary = "新增排班")
    @RequireRole({4})
    @PostMapping
    public Result<Long> create(@RequestBody ScheduleSaveRequest request) {
        return Result.success(scheduleService.create(request));
    }

    @Operation(summary = "编辑排班")
    @RequireRole({4})
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody ScheduleSaveRequest request) {
        scheduleService.update(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "删除排班")
    @RequireRole({4})
    @DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        scheduleService.delete(id);
        return Result.success("删除成功");
    }
}
