package backend.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 病历查询条件
 */
@Data
public class MedicalRecordQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    private Long patientId;
    /** 患者姓名 / 诊断 模糊搜索 */
    private String keyword;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
    private Integer status;
}
