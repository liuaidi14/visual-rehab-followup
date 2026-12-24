package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.PageResult;
import backend.dto.PortalCheckinRequest;
import backend.dto.PortalFollowupVO;
import backend.dto.PortalOverviewVO;
import backend.dto.PortalPlanVO;
import backend.dto.ScaleRecordVO;
import backend.dto.ScaleVO;
import backend.service.PatientPortalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 患者自助端（手机端）
 * 整个控制器只对 role=1 开放；患者身份一律由 token 反查，不接收前端传 patientId
 */
@Slf4j
@Tag(name = "患者自助端")
@RestController
@RequestMapping("/portal")
@RequireRole({1})
public class PatientPortalController {

    @Autowired
    private PatientPortalService patientPortalService;

    @Operation(summary = "首页概览")
    @GetMapping("/overview")
    public Result<PortalOverviewVO> overview() {
        return Result.success(patientPortalService.overview());
    }

    @Operation(summary = "我的随访记录")
    @GetMapping("/followups")
    public Result<PageResult<PortalFollowupVO>> followups(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        return Result.success(patientPortalService.myFollowups(pageNum, pageSize));
    }

    @Operation(summary = "我的随访计划")
    @GetMapping("/plans")
    public Result<List<PortalPlanVO>> plans() {
        return Result.success(patientPortalService.myPlans());
    }

    @Operation(summary = "可自评的量表")
    @GetMapping("/scales")
    public Result<List<ScaleVO>> scales() {
        return Result.success(patientPortalService.availableScales());
    }

    @Operation(summary = "我的自评记录")
    @GetMapping("/scales/records")
    public Result<PageResult<ScaleRecordVO>> scaleRecords(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        return Result.success(patientPortalService.myScaleRecords(pageNum, pageSize));
    }

    @Operation(summary = "提交自评")
    @PostMapping("/scales/submit")
    public Result<Map<String, Object>> submitScale(@RequestBody PortalScaleSubmitBody body) {
        Long id = patientPortalService.submitScale(body.getScaleId(), body.getAnswerScores());
        return Result.success(Map.of("id", id));
    }

    @Operation(summary = "每日训练打卡")
    @PostMapping("/checkin")
    public Result<String> checkin(@RequestBody PortalCheckinRequest request) {
        return Result.success(patientPortalService.checkin(request));
    }

    /** 只允许患者提交量表 ID 与逐题得分，患者身份不从请求里取 */
    @lombok.Data
    public static class PortalScaleSubmitBody {
        private Long scaleId;
        private List<Integer> answerScores;
    }
}
