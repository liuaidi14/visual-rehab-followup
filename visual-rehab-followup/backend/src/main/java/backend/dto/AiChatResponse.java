package backend.dto;

import lombok.Data;

import java.util.List;

/**
 * AI 回复结果
 */
@Data
public class AiChatResponse {

    /** 会话 ID */
    private Long conversationId;

    /** 用户消息 ID */
    private Long userMessageId;

    /** 助手消息 ID */
    private Long replyMessageId;

    /** 回复正文 */
    private String reply;

    /** 话题：1-训练方案 2-用眼生活 3-心理与家庭 4-事务办理 */
    private Integer topic;

    private String topicName;

    /** 回复来源：rag / bailian / local / rule */
    private String source;

    /** 当前模式：bailian / local */
    private String mode;

    /** 是否命中风险关键词 */
    private Boolean risk;

    /** 是否建议（或已）转人工 */
    private Boolean suggestTransfer;

    /** 命中的知识库条目标题（兼容旧字段） */
    private List<String> references;

    /** 检索依据（RAG 引用溯源，含分数与是否被模型引用） */
    private List<CitationVO> citations;

    /** 本次耗时（毫秒） */
    private Integer costMs;

    /** 会话累计消息数 */
    private Integer messageCount;
}
