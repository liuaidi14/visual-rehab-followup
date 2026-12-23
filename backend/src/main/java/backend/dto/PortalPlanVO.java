package backend.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 患者可见的随访计划
 */
@Data
public class PortalPlanVO {
    private Long id;
    private LocalDate nextFollowupDate;
    private String followupFrequency;
    private Integer planStatus;
    private String consultantName;
    /** 距今天数，负数已逾期 */
    private Long daysToFollowup;
}
