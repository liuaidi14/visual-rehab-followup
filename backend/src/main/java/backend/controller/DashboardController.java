package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.ConsultantRankVO;
import backend.dto.DashboardOverviewVO;
import backend.dto.HospitalCompareVO;
import backend.dto.NameValueVO;
import backend.dto.TrendPointVO;
import backend.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "管理端数据看板")
@RequireRole({4, 5}) // 5=区域经理，数据范围由服务层按区域收窄
@RestController
@RequestMapping("/dashboard")
public class DashboardController {

    @Autowired
    private DashboardService dashboardService;

    @Operation(summary = "总览卡片（患者/随访/预警/病历）")
    @GetMapping("/overview")
    public Result<DashboardOverviewVO> overview() {
        return Result.success(dashboardService.overview());
    }

    @Operation(summary = "病种分布 TOP10")
    @GetMapping("/disease-distribution")
    public Result<List<NameValueVO>> diseaseDistribution() {
        return Result.success(dashboardService.diseaseDistribution());
    }

    @Operation(summary = "随访方式分布（微信/电话/现场）")
    @GetMapping("/followup-type")
    public Result<List<NameValueVO>> followupType() {
        return Result.success(dashboardService.followupTypeDistribution());
    }

    @Operation(summary = "随访趋势（近 N 天，默认7）")
    @GetMapping("/followup-trend")
    public Result<List<TrendPointVO>> followupTrend(@RequestParam(defaultValue = "7") int days) {
        return Result.success(dashboardService.followupTrend(days));
    }

    @Operation(summary = "新增患者趋势（近 N 天，默认7）")
    @GetMapping("/patient-trend")
    public Result<List<TrendPointVO>> patientTrend(@RequestParam(defaultValue = "7") int days) {
        return Result.success(dashboardService.patientTrend(days));
    }

    @Operation(summary = "顾问工作量排名")
    @GetMapping("/consultant-rank")
    public Result<List<ConsultantRankVO>> consultantRank(@RequestParam(defaultValue = "10") int limit) {
        return Result.success(dashboardService.consultantRank(limit));
    }

    @Operation(summary = "医院/区域对比")
    @GetMapping("/hospital-comparison")
    public Result<List<HospitalCompareVO>> hospitalComparison() {
        return Result.success(dashboardService.hospitalComparison());
    }
}
