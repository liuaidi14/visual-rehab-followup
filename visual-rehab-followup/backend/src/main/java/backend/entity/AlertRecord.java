package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("alert_records")
public class AlertRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer alertType; // 1-流失预警，2-集中空档预警，3-异常指标，4-飞单嫌疑
    private String ruleCode; // 触发规则编码（alert_rules.rule_code）
    private Long patientId;
    private Long consultantId;
    private String alertContent;
    private String evidenceJson; // 证据快照（风险因子/打卡序列等）
    private Integer alertLevel; // 1-普通，2-重要，3-紧急
    private Integer riskScore; // 生成时风险评分 0-100
    private Integer handleStatus; // 0-未处理，1-已处理
    private Long handleUserId;
    private LocalDateTime handleTime;
    private String handleRemark;
    private String handleResult; // CONTACTED / PLAN_ADJUSTED / REVISIT_BOOKED / CLOSED
    private LocalDateTime createTime;
}
