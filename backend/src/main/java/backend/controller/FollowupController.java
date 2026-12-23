package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.FollowupRecordQueryRequest;
import backend.dto.FollowupRecordSaveRequest;
import backend.dto.FollowupRecordVO;
import backend.dto.FollowupStatisticsVO;
import backend.dto.PageResult;
import backend.service.FollowupService;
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
@Tag(name = "随访记录")
@RestController
@RequireRole({2, 3, 4, 5}) // 5=区域经理，只读
@RequestMapping("/followup")
public class FollowupController {

    @Autowired
    private FollowupService followupService;

    @Operation(summary = "分页查询随访记录（按角色数据隔离）")
    @GetMapping("/page")
    public Result<PageResult<FollowupRecordVO>> page(FollowupRecordQueryRequest request) {
        return Result.success(followupService.pageQuery(request));
    }

    @Operation(summary = "随访记录详情（含逐题明细）")
    @GetMapping("/{id}")
    public Result<FollowupRecordVO> detail(@PathVariable Long id) {
        return Result.success(followupService.getDetail(id));
    }

    @Operation(summary = "新增随访记录（自动联动患者状态/随访计划/异常预警）")
    @RequireRole({2, 3, 4})
    @PostMapping
    public Result<Long> create(@RequestBody FollowupRecordSaveRequest request) {
        return Result.success(followupService.create(request));
    }

    @Operation(summary = "编辑随访记录")
    @RequireRole({2, 3, 4})
    @PutMapping("/{id}")
    public Result<String> update(@PathVariable Long id, @RequestBody FollowupRecordSaveRequest request) {
        followupService.update(id, request);
        return Result.success("修改成功");
    }

    @Operation(summary = "删除随访记录")
    @RequireRole({4})
    @DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        followupService.delete(id);
        return Result.success("删除成功");
    }

    @Operation(summary = "随访统计（今日/本月/累计/待随访/预警）")
    @GetMapping("/statistics")
    public Result<FollowupStatisticsVO> statistics() {
        return Result.success(followupService.statistics());
    }
}
