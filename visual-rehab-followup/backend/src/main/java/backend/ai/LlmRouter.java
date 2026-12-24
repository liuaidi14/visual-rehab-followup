package backend.ai;

import backend.config.AiProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Consumer;

/**
 * 生成引擎路由：默认 Spring AI ChatModel；{@code ai.engine=bailian} 或 Spring AI 不可用时走旧客户端。
 */
@Primary
@Component
public class LlmRouter implements LlmClient {

    private final AiProperties properties;
    private final SpringAiLlmClient springAiLlmClient;
    private final BailianClient bailianClient;

    public LlmRouter(AiProperties properties, SpringAiLlmClient springAiLlmClient, BailianClient bailianClient) {
        this.properties = properties;
        this.springAiLlmClient = springAiLlmClient;
        this.bailianClient = bailianClient;
    }

    private LlmClient target() {
        if (properties.useBailianEngine()) {
            return bailianClient.available() ? bailianClient : springAiLlmClient;
        }
        return springAiLlmClient.available() ? springAiLlmClient : bailianClient;
    }

    @Override
    public boolean available() {
        return springAiLlmClient.available() || bailianClient.available();
    }

    @Override
    public String engineName() {
        return target().engineName();
    }

    @Override
    public LlmResult chat(List<LlmMessage> messages) {
        return target().chat(messages);
    }

    @Override
    public LlmResult chat(List<LlmMessage> messages, double temperature, int maxTokens) {
        return target().chat(messages, temperature, maxTokens);
    }

    @Override
    public LlmResult chatStream(List<LlmMessage> messages, Consumer<String> onDelta) {
        return target().chatStream(messages, onDelta);
    }

    @Override
    public LlmResult chatStream(List<LlmMessage> messages, double temperature, int maxTokens,
                                Consumer<String> onDelta) {
        return target().chatStream(messages, temperature, maxTokens, onDelta);
    }
}
