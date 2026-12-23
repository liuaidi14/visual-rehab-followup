package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("followup_records")
public class FollowupRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private Long consultantId;
    private Long doctorId;
    private Long hospitalId;
    private Long templateId;
    private Integer followupType; // 1-微信，2-电话，3-现场
    private LocalDateTime followupDate;
    private String contentSummary;
    private String audioUrl; // OSS地址
    private String symptomText; // 语音转文字
    private Integer complianceScore; // 1-5分
    private Integer completionRate; // 训练完成度 0-100（%）
    private Integer isAbnormal; // 0-无，1-有（触发预警）
    private LocalDate nextFollowupDate;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}