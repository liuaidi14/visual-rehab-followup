package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("patients")
public class Patient {
    @TableId(type = IdType.AUTO)
    private Long id;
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
    private Integer belongStatus; // 1-归属公司，2-归属医生，3-归属顾问
    private Integer followupStatus; // 1-待随访，2-随访中，3-已随访，4-流失预警，5-已流失
    private Integer followupCompliance; // 1-5分
    private LocalDate nextFollowupDate;
    private String source;
    private String remark;
    private Integer status; // 0-正常，1-流失预警，2-已流失，3-已结案
    private LocalDateTime closedAt; // 结案时间
    private String closeReason; // 结案原因
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}