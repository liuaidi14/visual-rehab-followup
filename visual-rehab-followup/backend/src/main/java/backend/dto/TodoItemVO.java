package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作台待办项（把预警 / AI 转人工 / 随访计划统一成一张卡片）
 */
@Data
public class TodoItemVO {

    /** ALERT-预警，AI_TRANSFER-AI 转人工，FOLLOWUP-随访计划 */
    private String type;

    private String typeName;

    /** 1-普通 2-重要 3-紧急 */
    private Integer level;

    private String title;

    private String content;

    /** 业务主键：预警 ID / 会话 ID / 计划 ID */
    private Long bizId;

    private Long patientId;

    private String patientName;

    /** 业务时间：预警创建时间 / 转人工时间 / 计划随访日期 */
    private LocalDateTime bizTime;

    /** 建议动作，前端可直接作为按钮文案 */
    private String action;
}
