package backend.service;

import backend.ai.AiStreamHandler;
import backend.dto.AiChatRequest;
import backend.dto.AiChatResponse;
import backend.dto.AiConversationQueryRequest;
import backend.dto.AiConversationVO;
import backend.dto.AiFeedbackRequest;
import backend.dto.AiMessageVO;
import backend.dto.PageResult;

import java.util.List;
import java.util.Map;

/**
 * AI 康复助手服务
 */
public interface AiChatService {

    /**
     * 发送消息，返回 AI 回复（内部完成：风险识别 → 上下文组装 → 大模型/本地降级 → 落库）
     */
    AiChatResponse chat(AiChatRequest request);

    /**
     * 流式发送消息：逐段回调，结束后落库。
     * 调用方需自行处理线程上下文（UserContext 是 ThreadLocal）。
     */
    void chatStream(AiChatRequest request, AiStreamHandler handler);

    /**
     * 我的会话列表
     */
    PageResult<AiConversationVO> pageConversations(AiConversationQueryRequest request);

    /**
     * 会话详情
     */
    AiConversationVO getConversation(Long id);

    /**
     * 会话消息历史（时间正序）
     */
    List<AiMessageVO> listMessages(Long conversationId);

    /**
     * 删除会话（逻辑删除，连带消息）
     */
    void deleteConversation(Long conversationId);

    /**
     * 转人工
     */
    void transferToHuman(Long conversationId, String reason);

    /**
     * 标记转人工已跟进（顾问处理后从工作台待办中移除）
     */
    void handleTransfer(Long conversationId);

    /**
     * 结束会话
     */
    void closeConversation(Long conversationId);

    /**
     * 回答反馈（点赞/点踩，幂等：同一用户对同一条消息只保留最新一次）
     */
    void submitFeedback(Long messageId, AiFeedbackRequest request);

    /**
     * 当前 AI 运行模式与配置状态（前端用于提示"当前为本地知识库模式"）
     */
    Map<String, Object> status();
}
