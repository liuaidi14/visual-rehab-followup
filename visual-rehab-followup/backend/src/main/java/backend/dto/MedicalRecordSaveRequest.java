package backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 病历新增/编辑请求
 */
@Data
public class MedicalRecordSaveRequest {
    private Long patientId;
    private LocalDateTime visitDate;
    /** 病历类型：验光单/眼底照/诊断证明/训练记录/其他 */
    private String recordType;
    private String diagnosis;
    private String prescription;
    private BigDecimal visualAcuityLeft;
    private BigDecimal visualAcuityRight;
    private String intraocularPressure;
    /** 附件地址列表（图片/PDF） */
    private List<String> imageUrls;
    private String notes;
    /** 1-治疗中 2-已康复/结案 */
    private Integer status;
}
