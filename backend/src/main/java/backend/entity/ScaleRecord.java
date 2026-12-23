package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("scale_records")
public class ScaleRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private Long scaleId;
    private Long consultantId;
    private BigDecimal totalScore;
    private String resultLevel;
    private String answerJson; // 逐题答案JSON
    private LocalDateTime assessDate;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
