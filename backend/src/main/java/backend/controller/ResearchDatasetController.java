package backend.controller;

import backend.common.RequireRole;
import backend.common.Result;
import backend.dto.PageResult;
import backend.dto.ResearchApplyRequest;
import backend.dto.ResearchDatasetVO;
import backend.service.ResearchDatasetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * 科研数据导出（需审批）：医生提交申请 → 管理员审批 → 通过后可下载匿名化 CSV
 */
@Tag(name = "科研数据导出")
@RestController
@RequireRole({2, 3, 4})
@RequestMapping("/research")
public class ResearchDatasetController {

    @Autowired
    private ResearchDatasetService researchDatasetService;

    @Operation(summary = "提交导出申请")
    @PostMapping("/apply")
    public Result<Long> apply(@RequestBody ResearchApplyRequest request) {
        return Result.success(researchDatasetService.apply(request));
    }

    @Operation(summary = "我的申请 / 全部申请（管理员）")
    @GetMapping("/page")
    public Result<PageResult<ResearchDatasetVO>> page(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) Integer status) {
        return Result.success(researchDatasetService.pageQuery(pageNum, pageSize, status));
    }

    @Operation(summary = "审批（仅管理员）")
    @RequireRole({4})
    @PostMapping("/{id}/approve")
    public Result<String> approve(@PathVariable Long id,
                                  @RequestParam boolean pass,
                                  @RequestParam(required = false) String remark) {
        researchDatasetService.approve(id, pass, remark);
        return Result.success(pass ? "已通过" : "已驳回");
    }

    @Operation(summary = "下载数据集（仅审批通过）")
    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long id) {
        String csv = researchDatasetService.exportCsv(id);
        String filename = "research_dataset_" + LocalDate.now() + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
