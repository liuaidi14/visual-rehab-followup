package backend.ai;

import backend.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Spring AI ChatModel 实现（OpenAI 兼容协议 → DashScope）。
 *
 * <p>和 {@link BailianClient} 走同一个 DashScope 兼容端点与同一个 Key，
 * 区别是底层由 Spring AI 的 OpenAiChatModel 负责；RAG 链路默认使用本实现，
 * 通过 {@code ai.engine=bailian} 可随时切回旧客户端做对照/兜底。</p>
 */
@Component
public class SpringAiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(SpringAiLlmClient.class);

    private final AiProperties properties;
    private volatile ChatModel chatModel;

    public SpringAiLlmClient(AiProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean available() {
        return properties.isEnabled() && properties.isConfigured();
    }

    @Override
    public String engineName() {
        return "spring-ai";
    }

    private ChatModel model() {
        ChatModel local = chatModel;
        if (local != null) {
            return local;
        }
        synchronized (this) {
            if (chatModel == null) {
                OpenAiApi api = OpenAiApi.builder()
                        .baseUrl(trimTrailingSlash(properties.getBaseUrl()))
                        .apiKey(properties.getApiKey().trim())
                        .completionsPath("/chat/completions")
                        .embeddingsPath("/embeddings")
                        .build();
                chatModel = OpenAiChatModel.builder()
                        .openAiApi(api)
                        .defaultOptions(OpenAiChatOptions.builder()
                                .model(properties.getModel())
                                .temperature(properties.getTemperature())
                                .maxTokens(properties.getMaxTokens())
                                .build())
                        .build();
            }
            return chatModel;
        }
    }

    private Prompt prompt(List<LlmMessage> messages, double temperature, int maxTokens) {
        List<Message> list = new ArrayList<>();
        for (LlmMessage m : messages) {
            switch (m.role()) {
                case "system" -> list.add(new SystemMessage(m.content()));
                case "assistant" -> list.add(new AssistantMessage(m.content()));
                default -> list.add(new UserMessage(m.content()));
            }
        }
        double temp = temperature > 0 ? temperature : properties.getTemperature();
        int max = maxTokens > 0 ? maxTokens : properties.getMaxTokens();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(properties.getModel())
                .temperature(temp)
                .maxTokens(max)
                .streamUsage(true)
                .build();
        return new Prompt(list, options);
    }

    @Override
    public LlmResult chat(List<LlmMessage> messages) {
        return chat(messages, properties.getTemperature(), properties.getMaxTokens());
    }

    @Override
    public LlmResult chat(List<LlmMessage> messages, double temperature, int maxTokens) {
        if (!available()) {
            throw new LlmException("未配置 DASHSCOPE_API_KEY，跳过 Spring AI 调用");
        }
        long start = System.currentTimeMillis();
        try {
            ChatResponse resp = model().call(prompt(messages, temperature, maxTokens));
            if (resp == null || resp.getResult() == null || resp.getResult().getOutput() == null) {
                throw new LlmException("Spring AI 返回内容为空");
            }
            String content = resp.getResult().getOutput().getText();
            if (content == null || content.isBlank()) {
                throw new LlmException("Spring AI 返回内容为空");
            }
            int p = 0, c = 0;
            if (resp.getMetadata() != null && resp.getMetadata().getUsage() != null) {
                Integer pt = resp.getMetadata().getUsage().getPromptTokens();
                Integer ct = resp.getMetadata().getUsage().getCompletionTokens();
                p = pt == null ? 0 : pt;
                c = ct == null ? 0 : ct;
            }
            int cost = (int) (System.currentTimeMillis() - start);
            return new LlmResult(content.trim(), p, c, cost, properties.getModel());
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Spring AI 同步调用失败：{}", e.getMessage());
            throw new LlmException("Spring AI 调用失败：" + e.getMessage(), e);
        }
    }

    @Override
    public LlmResult chatStream(List<LlmMessage> messages, Consumer<String> onDelta) {
        return chatStream(messages, properties.getTemperature(), properties.getMaxTokens(), onDelta);
    }

    @Override
    public LlmResult chatStream(List<LlmMessage> messages, double temperature, int maxTokens,
                                Consumer<String> onDelta) {
        if (!available()) {
            throw new LlmException("未配置 DASHSCOPE_API_KEY，跳过 Spring AI 调用");
        }
        long start = System.currentTimeMillis();
        StringBuilder full = new StringBuilder();
        int[] tokens = new int[2];
        try {
            Iterable<ChatResponse> iterable = model().stream(prompt(messages, temperature, maxTokens)).toIterable();
            for (ChatResponse resp : iterable) {
                if (resp == null) {
                    continue;
                }
                if (resp.getResult() != null && resp.getResult().getOutput() != null) {
                    String piece = resp.getResult().getOutput().getText();
                    if (piece != null && !piece.isEmpty()) {
                        full.append(piece);
                        if (onDelta != null) {
                            onDelta.accept(piece);
                        }
                    }
                }
                if (resp.getMetadata() != null && resp.getMetadata().getUsage() != null) {
                    Integer pt = resp.getMetadata().getUsage().getPromptTokens();
                    Integer ct = resp.getMetadata().getUsage().getCompletionTokens();
                    if (pt != null && pt > 0) {
                        tokens[0] = pt;
                    }
                    if (ct != null && ct > 0) {
                        tokens[1] = ct;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Spring AI 流式调用失败：{}", e.getMessage());
            throw new LlmException("Spring AI 流式调用失败：" + e.getMessage(), e);
        }
        String content = full.toString().trim();
        if (content.isEmpty()) {
            throw new LlmException("Spring AI 流式返回内容为空");
        }
        int cost = (int) (System.currentTimeMillis() - start);
        return new LlmResult(content, tokens[0], tokens[1], cost, properties.getModel());
    }

    private String trimTrailingSlash(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        String s = url.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
