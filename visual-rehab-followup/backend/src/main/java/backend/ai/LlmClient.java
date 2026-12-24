package backend.ai;

import java.util.List;
import java.util.function.Consumer;

/**
 * 大模型调用统一接口（生成层可切换 Spring AI ChatModel / 旧自建 HTTP 客户端）
 */
public interface LlmClient {

    /** 是否可用真实大模型 */
    boolean available();

    /** 同步对话补全 */
    LlmResult chat(List<LlmMessage> messages);

    /** 流式对话补全：每收到一段文本回调一次 */
    LlmResult chatStream(List<LlmMessage> messages, Consumer<String> onDelta);

    /** 指定采样参数的同步补全（RAG 闭卷场景用低温） */
    default LlmResult chat(List<LlmMessage> messages, double temperature, int maxTokens) {
        return chat(messages);
    }

    /** 指定采样参数的流式补全 */
    default LlmResult chatStream(List<LlmMessage> messages, double temperature, int maxTokens,
                                 Consumer<String> onDelta) {
        return chatStream(messages, onDelta);
    }

    /** 引擎名：spring-ai / bailian */
    default String engineName() {
        return "unknown";
    }
}
