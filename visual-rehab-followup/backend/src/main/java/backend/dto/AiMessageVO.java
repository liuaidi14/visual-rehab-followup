package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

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

    /** 引用溯源（刷新会话后仍可恢复） */
    private List<CitationVO> citations;

    /** 生成耗时（毫秒） */
    private Integer costMs;

    private LocalDateTime createTime;
}
