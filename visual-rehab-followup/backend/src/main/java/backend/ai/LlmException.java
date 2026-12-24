package backend.ai;

/**
 * 大模型调用异常，上层捕获后统一降级到本地知识库
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
