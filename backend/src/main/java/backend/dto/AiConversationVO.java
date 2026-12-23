package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 会话列表项
 */
@Data
public class AiConversationVO {

    private Long id;

    private String title;

    private Long patientId;

    private String patientName;

    private Integer topic;

    private String topicName;

    /** 1-进行中 2-已转人工 3-已结束 */
    private Integer status;

    private String statusName;

    private Integer messageCount;

    private String lastMessage;

    private LocalDateTime lastTime;

    private LocalDateTime createTime;
}
