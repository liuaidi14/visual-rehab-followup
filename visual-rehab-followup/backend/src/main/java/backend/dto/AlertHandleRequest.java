package backend.dto;

import lombok.Data;

/**
 * 预警处理请求
 */
@Data
public class AlertHandleRequest {
    /** 处置说明（前端必填） */
    private String handleRemark;
    /** 处置结果分类：CONTACTED 已联系 / PLAN_ADJUSTED 已调整方案 / REVISIT_BOOKED 已约复查 / CLOSED 无需处理 */
    private String handleResult;
}
