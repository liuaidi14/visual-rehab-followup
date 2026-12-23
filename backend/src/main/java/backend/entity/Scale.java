package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("scales")
public class Scale {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String scaleName;
    private String scaleCode;
    private Integer scaleType; // 1-视力与屈光，2-训练依从性，3-用眼行为，4-生活质量，5-自定义
    private String questionJson; // 题目+选项JSON
    private String scoreRule;
    private Integer status; // 1-启用，0-停用
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
