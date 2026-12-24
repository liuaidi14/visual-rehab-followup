package backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * AI 助手配置（阿里百炼 / DashScope，OpenAI 兼容模式）+ RAG 检索参数
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    /** 总开关 */
    private boolean enabled = true;

    /** 百炼 API Key，为空时自动降级为本地知识库 */
    private String apiKey;

    /** OpenAI 兼容模式地址 */
    private String baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1";

    /** 模型名：qwen-turbo / qwen-plus / qwen-max */
    private String model = "qwen-plus";

    /** 采样温度 */
    private double temperature = 0.7;

    /** 单次回复最大 token */
    private int maxTokens = 900;

    /** 请求超时（秒） */
    private int timeoutSeconds = 60;

    /** 携带历史轮数（1 轮 = 一问一答） */
    private int historyTurns = 10;

    /** 知识库召回条数（旧关键词通道，降级用） */
    private int faqTop = 3;

    /** 生成引擎：spring-ai（默认，Spring AI ChatModel）/ bailian（旧自建 HTTP 客户端兜底） */
    private String engine = "spring-ai";

    /** RAG 检索参数 */
    private Rag rag = new Rag();

    @Data
    public static class Rag {

        /** RAG 总开关；关闭后问答回到“关键词 FAQ + 本地兜底”旧链路 */
        private boolean enabled = true;

        private String embeddingModel = "text-embedding-v3";

        private int embeddingDimensions = 1024;

        /** 每批送去 embedding 的 chunk 数（DashScope 批量上限内） */
        private int embedBatchSize = 10;

        /** 单路召回条数 */
        private int recallK = 10;

        /** 送入 prompt 的片段数 */
        private int topK = 4;

        /** 最终相似度阈值（低于则拒答），由 rag_eval 校准 */
        private double minScore = 0.45;

        /** 召回下限（向量库侧粗筛阈值，保证 RRF 有候选） */
        private double recallFloor = 0.20;

        /** RAG 生成温度 */
        private double temperature = 0.3;

        /** 片段送 prompt 的最大字符数 */
        private int maxSnippetChars = 400;

        /** 自适应查询改写（置信低才触发） */
        private Rewrite rewrite = new Rewrite();

        /** Cross-Encoder 重排 */
        private Rerank rerank = new Rerank();

        @Data
        public static class Rewrite {
            private boolean enabled = true;
            /** 当向量最高分低于该值时触发改写 */
            private double triggerScore = 0.55;
            private int maxQueries = 2;
        }

        @Data
        public static class Rerank {
            private boolean enabled = true;
            private String model = "gte-rerank-v2";
            private String url = "https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank";
            private int topN = 4;
            /** 送重排的候选数上限 */
            private int candidateK = 12;
        }
    }

    /** 是否已配置 Key，可走真实大模型 */
    public boolean isConfigured() {
        return StringUtils.hasText(apiKey) && !"your_dashscope_api_key".equals(apiKey.trim());
    }

    /** 实际生效的模式：bailian / local */
    public String effectiveMode() {
        return (enabled && isConfigured()) ? "bailian" : "local";
    }

    /** RAG 是否具备在线条件（开关 + Key） */
    public boolean ragOnline() {
        return enabled && isConfigured() && rag != null && rag.isEnabled();
    }

    public boolean useBailianEngine() {
        return "bailian".equalsIgnoreCase(engine == null ? "" : engine.trim());
    }
}
