package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 会话
 */
@Data
@TableName("ai_conversations")
public class AiConversation {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long patientId;

    private String title;

    /** 1-训练方案，2-用眼生活，3-心理与家庭，4-事务办理 */
    private Integer topic;

    /** 1-进行中，2-已转人工，3-已结束 */
    private Integer status;

    private Integer messageCount;

    private String lastMessage;

    private LocalDateTime lastTime;

    private String transferReason;

    private LocalDateTime transferTime;

    /** 转人工跟进状态：0-待跟进，1-已跟进 */
    private Integer transferHandleStatus;

    private Long transferHandleUserId;

    private LocalDateTime transferHandleTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
