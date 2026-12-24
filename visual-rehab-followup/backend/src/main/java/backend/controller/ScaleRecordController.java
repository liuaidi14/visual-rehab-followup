package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.PageResult;
import backend.dto.ScaleRecordSaveRequest;
import backend.dto.ScaleRecordVO;
import backend.dto.ScaleTrendPointVO;
import backend.service.ScaleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "量表评测")
@RestController
@RequireRole({2, 3, 4, 5}) // 5=区域经理，只读
@RequestMapping("/scale-record")
public class ScaleRecordController {

    @Autowired
    private ScaleService scaleService;

    @Operation(summary = "提交评测（总分自动求和并分级）")
    @RequireRole({2, 3, 4})
    @PostMapping
    public Result<Long> submit(@RequestBody ScaleRecordSaveRequest request) {
        return Result.success(scaleService.submitRecord(request));
    }

    @Operation(summary = "评测记录列表")
    @GetMapping("/page")
    public Result<PageResult<ScaleRecordVO>> page(@RequestParam(required = false) Long patientId,
                                                    @RequestParam(required = false) Long scaleId,
                                                    @RequestParam(defaultValue = "1") Integer pageNum,
                                                    @RequestParam(defaultValue = "10") Integer pageSize) {
        return Result.success(scaleService.pageRecords(patientId, scaleId, pageNum, pageSize));
    }

    @Operation(summary = "评测记录详情")
    @GetMapping("/{id}")
    public Result<ScaleRecordVO> detail(@PathVariable Long id) {
        return Result.success(scaleService.getRecordDetail(id));
    }

    @Operation(summary = "患者某量表分数趋势（折线图）")
    @GetMapping("/trend")
    public Result<List<ScaleTrendPointVO>> trend(@RequestParam Long patientId,
                                                   @RequestParam Long scaleId) {
        return Result.success(scaleService.trend(patientId, scaleId));
    }
}
