package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("patient_doctors")
public class PatientDoctor {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private Long beforeUserId;
    private Long afterUserId;
    private Integer changeType; // 1-分配，2-离职转移，3-抢单
    private String changeReason;
    private Long operatorId;
    private LocalDateTime createTime;
}