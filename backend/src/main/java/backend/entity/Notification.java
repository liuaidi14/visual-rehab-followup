package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("notifications")
public class Notification {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Integer msgType; // 1-订阅消息，2-短信，3-站内信
    private String title;
    private String content;
    private String bizType;
    private Long bizId;
    private Integer sendStatus; // 0-待发送，1-已发送，2-失败
    private LocalDateTime sendTime;
    private String failReason;
    private LocalDateTime createTime;
}
