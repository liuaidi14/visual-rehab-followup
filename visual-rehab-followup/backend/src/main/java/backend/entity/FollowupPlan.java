package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("followup_plans")
public class FollowupPlan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private Long consultantId;
    private LocalDate nextFollowupDate;
    private String followupFrequency;
    private Integer planStatus; // 1-待执行，2-执行中，3-已完成，4-已失效
    private LocalDateTime remindTime;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}