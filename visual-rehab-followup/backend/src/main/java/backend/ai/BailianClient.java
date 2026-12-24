package backend.ai;

import backend.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 阿里百炼（DashScope）客户端。
 *
 * <p>走百炼的 OpenAI 兼容端点 {@code {base-url}/chat/completions}，因此协议与 OpenAI 一致，
 * 后续要换成其它兼容 OpenAI 协议的模型（DeepSeek、Moonshot 等）只需改 base-url 与 model。</p>
 *
 * <p>用 JDK 自带 HttpClient，不引入额外 HTTP 依赖；任何失败都抛 {@link LlmException}，
 * 由上层降级到本地知识库，保证 AI 模块在没有 Key 或网络不通时依然可用。</p>
 */
@Component
public class BailianClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(BailianClient.class);

    private final AiProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient;

    public BailianClient(AiProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    /**
     * 是否可用真实大模型
     */
    @Override
    public boolean available() {
        return properties.isEnabled() && properties.isConfigured();
    }

    @Override
    public String engineName() {
        return "bailian";
    }

    /**
     * 发起一次对话补全
     *
     * @param messages 完整上下文（system + 历史 + 本轮问题）
     */
    @Override
    public LlmResult chat(List<LlmMessage> messages) {
        return chat(messages, properties.getTemperature(), properties.getMaxTokens());
    }

    @Override
    public LlmResult chat(List<LlmMessage> messages, double temperature, int maxTokens) {
        if (!available()) {
            throw new LlmException("未配置 DASHSCOPE_API_KEY，跳过百炼调用");
        }
        long start = System.currentTimeMillis();

        List<Map<String, String>> payloadMessages = new ArrayList<>();
        for (LlmMessage m : messages) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("role", m.role());
            item.put("content", m.content());
            payloadMessages.add(item);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", payloadMessages);
        body.put("temperature", temperature);
        body.put("max_tokens", maxTokens);
        body.put("stream", false);

        String json;
        try {
            json = objectMapper.writeValueAsString(body);
        } catch (IOException e) {
            throw new LlmException("构造请求体失败", e);
        }

        String url = trimTrailingSlash(properties.getBaseUrl()) + "/chat/completions";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + properties.getApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("百炼调用被中断", e);
        } catch (IOException e) {
            throw new LlmException("百炼网络异常：" + e.getMessage(), e);
        }

        int cost = (int) (System.currentTimeMillis() - start);
        if (response.statusCode() != 200) {
            String snippet = response.body() == null ? "" : response.body();
            if (snippet.length() > 300) {
                snippet = snippet.substring(0, 300);
            }
            log.warn("百炼返回非 200：status={}, body={}", response.statusCode(), snippet);
            throw new LlmException("百炼返回 " + response.statusCode() + "：" + snippet);
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(response.body());
        } catch (IOException e) {
            throw new LlmException("解析百炼响应失败", e);
        }

        JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
        String content = contentNode.isMissingNode() ? "" : contentNode.asText("").trim();
        if (content.isEmpty()) {
            throw new LlmException("百炼返回内容为空");
        }

        JsonNode usage = root.path("usage");
        int promptTokens = usage.path("prompt_tokens").asInt(0);
        int completionTokens = usage.path("completion_tokens").asInt(0);

        return new LlmResult(content, promptTokens, completionTokens, cost, properties.getModel());
    }

    /**
     * 流式对话补全：每收到一段文本就回调一次，返回累计结果。
     *
     * <p>百炼 OpenAI 兼容模式的响应是标准 SSE：每行 {@code data: {json}}，以 {@code data: [DONE]} 结束。
     * 中途断流会抛 {@link LlmException}，调用方据此决定是否降级。</p>
     */
    @Override
    public LlmResult chatStream(List<LlmMessage> messages, java.util.function.Consumer<String> onDelta) {
        return chatStream(messages, properties.getTemperature(), properties.getMaxTokens(), onDelta);
    }

    @Override
    public LlmResult chatStream(List<LlmMessage> messages, double temperature, int maxTokens,
                                java.util.function.Consumer<String> onDelta) {
        if (!available()) {
            throw new LlmException("未配置 DASHSCOPE_API_KEY，跳过百炼调用");
        }
        long start = System.currentTimeMillis();

        List<Map<String, String>> payloadMessages = new ArrayList<>();
        for (LlmMessage m : messages) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("role", m.role());
            item.put("content", m.content());
            payloadMessages.add(item);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", payloadMessages);
        body.put("temperature", temperature);
        body.put("max_tokens", maxTokens);
        body.put("stream", true);

        String json;
        try {
            json = objectMapper.writeValueAsString(body);
        } catch (IOException e) {
            throw new LlmException("构造请求体失败", e);
        }

        String url = trimTrailingSlash(properties.getBaseUrl()) + "/chat/completions";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + properties.getApiKey())
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<java.util.stream.Stream<String>> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofLines());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("百炼调用被中断", e);
        } catch (IOException e) {
            throw new LlmException("百炼网络异常：" + e.getMessage(), e);
        }

        StringBuilder full = new StringBuilder();
        int promptTokens = 0;
        int completionTokens = 0;

        try (java.util.stream.Stream<String> lines = response.body()) {
            if (response.statusCode() != 200) {
                StringBuilder errorBody = new StringBuilder();
                lines.limit(3).forEach(errorBody::append);
                String snippet = errorBody.toString();
                if (snippet.length() > 300) {
                    snippet = snippet.substring(0, 300);
                }
                log.warn("百炼流式返回非 200：status={}, body={}", response.statusCode(), snippet);
                throw new LlmException("百炼返回 " + response.statusCode() + "：" + snippet);
            }

            java.util.Iterator<String> iterator = lines.iterator();
            while (iterator.hasNext()) {
                String line = iterator.next();
                if (line == null || line.isEmpty() || line.startsWith(":")) {
                    continue;
                }
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if ("[DONE]".equals(data)) {
                    break;
                }
                JsonNode node;
                try {
                    node = objectMapper.readTree(data);
                } catch (IOException e) {
                    // 单块解析失败不影响整体，跳过
                    continue;
                }
                JsonNode deltaNode = node.path("choices").path(0).path("delta").path("content");
                if (!deltaNode.isMissingNode() && !deltaNode.isNull()) {
                    String piece = deltaNode.asText("");
                    if (!piece.isEmpty()) {
                        full.append(piece);
                        if (onDelta != null) {
                            onDelta.accept(piece);
                        }
                    }
                }
                JsonNode usage = node.path("usage");
                if (usage.isObject()) {
                    promptTokens = usage.path("prompt_tokens").asInt(promptTokens);
                    completionTokens = usage.path("completion_tokens").asInt(completionTokens);
                }
            }
        } catch (LlmException e) {
            throw e;
        } catch (RuntimeException e) {
            // 底层流读取中断（连接被重置等）统一包成业务异常，交给上层降级
            throw new LlmException("读取百炼流失败：" + e.getMessage(), e);
        }

        String content = full.toString().trim();
        if (content.isEmpty()) {
            throw new LlmException("百炼流式返回内容为空");
        }
        int cost = (int) (System.currentTimeMillis() - start);
        return new LlmResult(content, promptTokens, completionTokens, cost, properties.getModel());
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