package backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 患者新增/编辑请求
 */
@Data
public class PatientSaveRequest {
    private Long userId;
    private Long hospitalId;
    private String medicalRecordNo;
    private String realName;
    private String phone;
    private LocalDate birthDate;
    private String idCardNo;
    private String primaryDisease;
    private String secondaryDisease;
    private BigDecimal visualAcuityLeft;
    private BigDecimal visualAcuityRight;
    private Long currentDoctorId;
    private Long currentConsultantId;
    private Integer belongStatus;
    private Integer followupStatus;
    private Integer followupCompliance;
    private LocalDate nextFollowupDate;
    private String source;
    private String remark;
}
