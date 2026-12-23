package backend.dto;

import lombok.Data;

/**
 * 管理端总览卡片
 */
@Data
public class DashboardOverviewVO {
    /** 患者总数 */
    private Long totalPatients;
    /** 今日新增患者 */
    private Long todayNewPatients;
    /** 本月新增患者 */
    private Long monthNewPatients;
    /** 今日随访次数 */
    private Long todayFollowups;
    /** 本月随访次数 */
    private Long monthFollowups;
    /** 待随访患者数 */
    private Long pendingPatients;
    /** 流失预警患者数 */
    private Long warningPatients;
    /** 未处理预警数 */
    private Long unhandledAlerts;
    /** 累计病历数 */
    private Long totalMedicalRecords;
    /** 活跃顾问数（本月有随访记录） */
    private Long activeConsultants;
    /** 在管患者（未结案未流失） */
    private Long onTrackPatients;
    /** 已结案患者 */
    private Long closedPatients;
    /** 已流失患者 */
    private Long lostPatients;
    /** 本月应随访计划数 */
    private Long monthPlanTotal;
    /** 本月已按期完成计划数 */
    private Long monthPlanDone;
    /** 随访完成率（%，一位小数） */
    private Double followupCompletionRate;
    /** 本月平均训练完成度（%） */
    private Double avgCompletionRate;
}
