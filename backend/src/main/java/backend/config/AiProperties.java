package backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * AI 助手配置（阿里百炼 / DashScope，OpenAI 兼容模式）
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

    /** 知识库召回条数 */
    private int faqTop = 3;

    /** 是否已配置 Key，可走真实大模型 */
    public boolean isConfigured() {
        return StringUtils.hasText(apiKey);
    }

    /** 实际生效的模式：bailian / local */
    public String effectiveMode() {
        return (enabled && isConfigured()) ? "bailian" : "local";
    }
}
