package backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 病历返回
 */
@Data
public class MedicalRecordVO {
    private Long id;
    private Long patientId;
    private String patientName;
    private Long doctorId;
    private String doctorName;
    private LocalDateTime visitDate;
    private String recordType;
    private String diagnosis;
    private String prescription;
    private BigDecimal visualAcuityLeft;
    private BigDecimal visualAcuityRight;
    private String intraocularPressure;
    private List<String> imageUrls;
    private String notes;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
