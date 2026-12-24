package backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 科研数据导出申请
 */
@Data
public class ResearchDatasetVO {
    private Long id;
    private Long doctorId;
    private String doctorName;
    /** 申请用途 */
    private String purpose;
    /** 筛选条件摘要，前端直接展示 */
    private String conditionText;
    private Integer extractStatus;
    private String extractStatusText;
    private Long approverId;
    private String approverName;
    private String approveRemark;
    private LocalDateTime approveTime;
    /** 是否已生成可下载文件（通过审批即可下载） */
    private Boolean downloadable;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 供前端回显的原始条件 */
    private String disease;
    private LocalDate startDate;
    private LocalDate endDate;
}
