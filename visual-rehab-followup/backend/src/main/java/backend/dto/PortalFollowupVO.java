package backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 患者端可见的随访记录
 * 刻意不返回内部备注（remark）、异常标记（isAbnormal）、明细题项等顾问侧字段
 */
@Data
public class PortalFollowupVO {
    private Long id;
    private LocalDateTime followupDate;
    /** 1-微信 2-电话 3-现场 4-患者自报 */
    private Integer followupType;
    private String contentSummary;
    private LocalDate nextFollowupDate;
    private String consultantName;
    /** 1 表示这条是患者自己在小程序里打卡产生的 */
    private Integer selfReported;
}
