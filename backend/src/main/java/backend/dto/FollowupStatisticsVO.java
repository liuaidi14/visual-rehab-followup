package backend.dto;

import lombok.Data;

/**
 * 随访首页统计
 */
@Data
public class FollowupStatisticsVO {
    /** 今日随访次数 */
    private Long todayCount;
    /** 本月随访次数 */
    private Long monthCount;
    /** 累计随访次数 */
    private Long totalCount;
    /** 待随访患者数（followup_status=1 或 2） */
    private Long pendingPatientCount;
    /** 流失预警患者数 */
    private Long warningPatientCount;
    /** 异常随访次数（本月） */
    private Long abnormalCount;
}
