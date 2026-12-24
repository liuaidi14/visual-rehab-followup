package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("followup_templates")
public class FollowupTemplate {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String templateName;
    private Integer templateType; // 1-术后康复，2-常规复查，3-专项科研
    private String contentJson; // 题目配置JSON
    private Integer status; // 1-启用，0-停用
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}