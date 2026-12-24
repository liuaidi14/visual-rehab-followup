package backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 患者端首页概览
 * 只包含患者本人可以看的信息，不含内部备注、预警等级等顾问侧字段
 */
@Data
public class PortalOverviewVO {
    private Long patientId;
    private String realName;
    /** 脱敏手机号 */
    private String phone;
    private Integer gender;
    private Integer age;
    private String primaryDisease;
    private String secondaryDisease;
    /** 责任顾问 / 主治医生 / 机构，用于「有困难找谁」 */
    private String consultantName;
    private String consultantPhone;
    private String doctorName;
    private String doctorPhone;
    private String hospitalName;
    private String medicalRecordNo;

    /** 下次随访日期，负数已逾期 */
    private LocalDate nextFollowupDate;
    private Long daysToFollowup;
    private Integer followupStatus;
    private Integer complianceScore;

    /** 累计随访次数 / 自评次数 */
    private Integer followupCount;
    private Integer scaleCount;

    /** 最近一次自评 */
    private String lastScaleName;
    private BigDecimal lastScore;
    private String lastLevel;
    private LocalDate lastAssessDate;

    /** 今天是否已经打卡 */
    private Boolean checkedInToday;
}
