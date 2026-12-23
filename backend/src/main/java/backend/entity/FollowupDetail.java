package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("followup_details")
public class FollowupDetail {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long recordId;
    private Long patientId;
    private String questionItem; // 随访模板条目
    private String answerContent;
    private Integer answerScore; // 1-5分
    private Integer operationSource; // 1-微信，2-电话，3-现场
    private LocalDateTime createTime;
}