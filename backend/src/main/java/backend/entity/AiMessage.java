package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 消息明细
 */
@Data
@TableName("ai_messages")
public class AiMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;

    /** user / assistant / system */
    private String role;

    private String content;

    /** text / remind / faq */
    private String contentType;

    private Integer topic;

    /** bailian / local / rule */
    private String source;

    private Long refFaqId;

    /** 1-命中风险关键词 */
    private Integer risk;

    private Integer promptTokens;

    private Integer completionTokens;

    private Integer costMs;

    private LocalDateTime createTime;

    @TableLogic
    private Integer deleted;
}
