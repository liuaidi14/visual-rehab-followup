package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预警记录返回
 */
@Data
public class AlertRecordVO {
    private Long id;
    private Integer alertType;
    private Long patientId;
    private String patientName;
    private Long consultantId;
    private String consultantName;
    private String alertContent;
    private Integer alertLevel;
    private Integer handleStatus;
    private Long handleUserId;
    private String handleUserName;
    private LocalDateTime handleTime;
    private String handleRemark;
    private LocalDateTime createTime;
}
