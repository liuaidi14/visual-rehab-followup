package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 量表评测提交
 */
@Data
public class ScaleRecordSaveRequest {
    private Long patientId;
    private Long scaleId;
    /** 逐题得分，总分自动求和 */
    private List<Integer> answerScores;
    private LocalDateTime assessDate;
    private String remark;
}
