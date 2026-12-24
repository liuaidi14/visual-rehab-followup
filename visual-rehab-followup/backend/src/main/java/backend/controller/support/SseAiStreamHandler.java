package backend.controller.support;

import backend.ai.AiStreamHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * 把服务层的流式回调适配成 SSE 事件。
 *
 * <p>事件协议：</p>
 * <pre>
 * event: meta   data: {"conversationId":8,"topic":3,"topicName":"训练方案","risk":false,"mode":"local"}
 * event: delta  data: {"text":"遮盖训练每天要戴多久..."}
 * event: done   data: {"replyMessageId":31,"source":"local","references":[...],"costMs":420}
 * event: error  data: {"message":"..."}
 * </pre>
 *
 * <p>data 一律用 JSON 字符串下发：SSE 的 data 行不能包含裸换行，
 * 走 JSON 序列化后换行会变成 {@code \n} 转义，前端 parse 后还原。</p>
 */
public class SseAiStreamHandler implements AiStreamHandler {

    private static final Logger log = LoggerFactory.getLogger(SseAiStreamHandler.class);

    private final SseEmitter emitter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SseAiStreamHandler(SseEmitter emitter) {
        this.emitter = emitter;
    }

    @Override
    public void onMeta(Map<String, Object> meta) {
        send("meta", meta);
    }

    @Override
    public void onDelta(String text) {
        send("delta", Map.of("text", text == null ? "" : text));
    }

    @Override
    public void onDone(Map<String, Object> result) {
        send("done", result);
        complete();
    }

    @Override
    public void onError(String message) {
        send("error", Map.of("message", message == null ? "未知错误" : message));
        complete();
    }

    private void send(String event, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            emitter.send(SseEmitter.event()
                    .name(event)
                    .data(json, MediaType.TEXT_PLAIN));
        } catch (Exception e) {
            // 客户端断开（关页面、切网）会走到这里，属于正常现象，不重复刷日志
            log.debug("SSE 发送失败，客户端可能已断开：event={}, {}", event, e.getMessage());
        }
    }

    private void complete() {
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // 已完成或已断开
        }
    }
}
