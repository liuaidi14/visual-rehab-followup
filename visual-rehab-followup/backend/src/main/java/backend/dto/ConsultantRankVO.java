package backend.dto;

import lombok.Data;

/**
 * 顾问工作量排名
 */
@Data
public class ConsultantRankVO {
    private Long consultantId;
    private String consultantName;
    /** 负责患者数 */
    private Long patientCount;
    /** 累计随访次数 */
    private Long totalFollowups;
    /** 本月随访次数 */
    private Long monthFollowups;
}
