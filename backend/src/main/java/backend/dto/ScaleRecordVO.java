package backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 量表评测记录返回
 */
@Data
public class ScaleRecordVO {
    private Long id;
    private Long patientId;
    private String patientName;
    private Long scaleId;
    private String scaleName;
    private Integer scaleType;
    private Long consultantId;
    private String consultantName;
    private BigDecimal totalScore;
    private String resultLevel;
    private String answerJson;
    private LocalDateTime assessDate;
    private String remark;
    private LocalDateTime createTime;
}
