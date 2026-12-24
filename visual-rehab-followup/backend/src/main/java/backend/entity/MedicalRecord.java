package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("medical_records")
public class MedicalRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private Long doctorId;
    private LocalDateTime visitDate;
    private String recordType; // 病历类型：验光单/眼底照/诊断证明/训练记录/其他
    private String diagnosis;
    private String prescription;
    private BigDecimal visualAcuityLeft;
    private BigDecimal visualAcuityRight;
    private String intraocularPressure;
    private String imageUrls; // 存储JSON数组字符串
    private String notes;
    private Integer status; // 1-治疗中，2-已康复/结案
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}