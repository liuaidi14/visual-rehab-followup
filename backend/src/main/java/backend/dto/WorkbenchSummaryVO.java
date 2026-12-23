package backend.dto;

import lombok.Data;

/**
 * 工作台概览（顾问/医生首页数字卡）
 */
@Data
public class WorkbenchSummaryVO {

    /** 名下在管患者数 */
    private Long patientCount;

    /** 本月已随访人数 */
    private Long followedThisMonth;

    /** 待随访患者数 */
    private Long pendingFollowup;

    /** 未处理预警数 */
    private Long alertUnhandled;

    /** AI 转人工待跟进数 */
    private Long aiTransferPending;

    /** 名下患者今日 AI 对话数 */
    private Long aiChatToday;
}
