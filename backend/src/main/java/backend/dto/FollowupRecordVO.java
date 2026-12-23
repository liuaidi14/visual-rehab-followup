package backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 随访记录返回
 */
@Data
public class FollowupRecordVO {
    private Long id;
    private Long patientId;
    private String patientName;
    /** 脱敏手机号 */
    private String patientPhone;
    private Long consultantId;
    private String consultantName;
    private Long doctorId;
    private String doctorName;
    private Long templateId;
    private Integer followupType;
    private LocalDateTime followupDate;
    private String contentSummary;
    private String audioUrl;
    private String symptomText;
    private Integer complianceScore;
    private Integer completionRate;
    private Integer isAbnormal;
    private LocalDate nextFollowupDate;
    private String remark;
    private LocalDateTime createTime;
    /** 逐题明细 */
    private List<FollowupDetailItem> details;
}
