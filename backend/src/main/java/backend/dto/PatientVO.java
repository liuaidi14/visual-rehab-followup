package backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 患者档案返回（手机号/身份证脱敏）
 */
@Data
public class PatientVO {
    private Long id;
    private Long userId;
    private Long hospitalId;
    private String medicalRecordNo;
    private String realName;
    /** 脱敏手机号：138****1234 */
    private String phone;
    private LocalDate birthDate;
    /** 脱敏身份证 */
    private String idCardNo;
    private Integer age;
    private String primaryDisease;
    private String secondaryDisease;
    private BigDecimal visualAcuityLeft;
    private BigDecimal visualAcuityRight;
    private Long currentDoctorId;
    private String currentDoctorName;
    private Long currentConsultantId;
    private String currentConsultantName;
    private Integer belongStatus;
    private Integer followupStatus;
    private Integer followupCompliance;
    private LocalDate nextFollowupDate;
    private String source;
    private Integer status;
    private LocalDateTime closedAt;
    private String closeReason;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
