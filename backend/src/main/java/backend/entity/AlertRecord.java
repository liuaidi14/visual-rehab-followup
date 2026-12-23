package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("alert_records")
public class AlertRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer alertType; // 1-流失预警，2-集中空档预警，3-异常指标
    private Long patientId;
    private Long consultantId;
    private String alertContent;
    private Integer alertLevel; // 1-普通，2-重要，3-紧急
    private Integer handleStatus; // 0-未处理，1-已处理
    private Long handleUserId;
    private LocalDateTime handleTime;
    private String handleRemark;
    private LocalDateTime createTime;
}
