package backend.dto;

import lombok.Data;

/**
 * AI 会话查询条件
 */
@Data
public class AiConversationQueryRequest {

    private Integer pageNum = 1;
    private Integer pageSize = 10;

    /** 话题筛选 */
    private Integer topic;

    /** 1-进行中 2-已转人工 3-已结束 */
    private Integer status;

    /** 仅管理员/顾问可用：按用户筛选 */
    private Long userId;

    /** 关键词（标题或最后一条消息） */
    private String keyword;
}
