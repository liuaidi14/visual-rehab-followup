package backend.ai;

/**
 * 一次大模型调用的结果
 *
 * @param content          回复正文
 * @param promptTokens     输入 token
 * @param completionTokens 输出 token
 * @param costMs           实际耗时（毫秒）
 * @param model            实际使用的模型
 */
public record LlmResult(String content,
                        int promptTokens,
                        int completionTokens,
                        int costMs,
                        String model) {
}
