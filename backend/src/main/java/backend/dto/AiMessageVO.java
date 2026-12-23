package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 消息项
 */
@Data
public class AiMessageVO {

    private Long id;

    private Long conversationId;

    /** user / assistant */
    private String role;

    private String content;

    private String contentType;

    private Integer topic;

    private String source;

    private Boolean risk;

    private LocalDateTime createTime;
}
