package backend.ai;

import java.util.Map;

/**
 * 流式回答回调。
 *
 * <p>服务层只负责"算出内容并逐段吐出"，具体是 SSE、WebSocket 还是别的传输由调用方决定，
 * 这样 {@code AiChatServiceImpl} 不用依赖任何 Web 类型。</p>
 */
public interface AiStreamHandler {

    /**
     * 会话元信息（会话 ID、话题、模式等），在第一个字符之前下发
     */
    void onMeta(Map<String, Object> meta);

    /**
     * 一段增量文本
     */
    void onDelta(String text);

    /**
     * 结束，附带落库后的消息 ID、来源、引用等
     */
    void onDone(Map<String, Object> result);

    /**
     * 出错
     */
    void onError(String message);
}
