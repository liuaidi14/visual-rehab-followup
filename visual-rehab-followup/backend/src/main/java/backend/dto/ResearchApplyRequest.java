package backend.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 提交科研数据导出申请
 */
@Data
public class ResearchApplyRequest {
    /** 研究用途/课题名称（必填，审批依据） */
    private String purpose;
    /** 病种筛选，空=全部 */
    private String disease;
    /** 随访日期区间 */
    private LocalDate startDate;
    private LocalDate endDate;
}
