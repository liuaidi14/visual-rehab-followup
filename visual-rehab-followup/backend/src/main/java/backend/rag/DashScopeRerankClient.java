package backend.rag;

import backend.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DashScope gte-rerank-v2 重排；失败返回空列表，由上层退化为 RRF 顺序（不让重排拖垮问答）。
 */
@Component
public class DashScopeRerankClient implements RerankClient {

    private static final Logger log = LoggerFactory.getLogger(DashScopeRerankClient.class);

    private final AiProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient;

    public DashScopeRerankClient(AiProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public boolean available() {
        AiProperties.Rag.Rerank cfg = properties.getRag() == null ? null : properties.getRag().getRerank();
        return properties.isEnabled() && properties.isConfigured() && cfg != null && cfg.isEnabled();
    }

    @Override
    public List<RerankItem> rerank(String query, List<String> docs, int topN) {
        List<RerankItem> result = new ArrayList<>();
        if (!available() || docs == null || docs.isEmpty()) {
            return result;
        }
        try {
            AiProperties.Rag.Rerank cfg = properties.getRag().getRerank();
            Map<String, Object> input = new LinkedHashMap<>();
            input.put("query", query);
            input.put("documents", docs);
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("return_documents", false);
            params.put("top_n", Math.max(1, topN));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", cfg.getModel());
            body.put("input", input);
            body.put("parameters", params);

            String json = objectMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(URI.create(cfg.getUrl()))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + properties.getApiKey().trim())
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                log.warn("gte-rerank 非 200：status={}, body={}", resp.statusCode(),
                        resp.body() == null ? "" : resp.body().substring(0, Math.min(200, resp.body().length())));
                return result;
            }
            JsonNode root = objectMapper.readTree(resp.body());
            JsonNode results = root.path("output").path("results");
            if (results.isArray()) {
                for (JsonNode n : results) {
                    int idx = n.path("index").asInt(-1);
                    double score = n.path("relevance_score").asDouble(0);
                    if (idx >= 0 && idx < docs.size()) {
                        result.add(new RerankItem(idx, score));
                    }
                }
            }
            result.sort(Comparator.comparingDouble(RerankItem::score).reversed());
        } catch (Exception e) {
            log.warn("gte-rerank 调用失败，退化为融合排序：{}", e.getMessage());
            return new ArrayList<>();
        }
        return result;
    }
}
