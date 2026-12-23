package backend.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工作台推送端点 {@code /ws/workbench}。
 *
 * <p>协议：</p>
 * <pre>
 * 客户端 -> 服务端   {"type":"ping"}                    心跳，建议 30s 一次
 * 服务端 -> 客户端   {"event":"connected","data":{...}}  连接成功，带 userId/角色/在线数
 * 服务端 -> 客户端   {"event":"pong"}                    心跳响应
 * 服务端 -> 客户端   {"event":"alert", ...}              新预警
 * 服务端 -> 客户端   {"event":"ai_transfer", ...}        AI 转人工（crisis=true 为危机）
 * </pre>
 *
 * <p>服务端只推“发生了什么”，不推完整待办列表 —— 前端收到任何事件后重新拉
 * {@code /workbench/todo} 即可，避免前后端各算一套聚合口径。</p>
 */
@Slf4j
@Component
public class WorkbenchWsHandler extends TextWebSocketHandler {

    /** 单条消息上限 64KB，推送内容都是小 JSON */
    private static final int MAX_MESSAGE_SIZE = 64 * 1024;
    /** 发送阻塞上限 10s，超过就断开这个连接，防止慢客户端占住线程 */
    private static final int SEND_TIME_LIMIT = 10_000;
    /** 单连接积压缓冲上限 512KB */
    private static final int BUFFER_SIZE_LIMIT = 512 * 1024;

    @Autowired
    private WsSessionRegistry registry;

    @Autowired
    private WsSender sender;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long userId = (Long) session.getAttributes().get(WsHandshakeInterceptor.ATTR_USER_ID);
        Integer role = (Integer) session.getAttributes().get(WsHandshakeInterceptor.ATTR_ROLE);
        if (userId == null) {
            // 理论上握手阶段已拦住，这里只是兜底
            closeQuietly(session, CloseStatus.NOT_ACCEPTABLE);
            return;
        }

        session.setTextMessageSizeLimit(MAX_MESSAGE_SIZE);
        WebSocketSession concurrent = new ConcurrentWebSocketSessionDecorator(
                session, SEND_TIME_LIMIT, BUFFER_SIZE_LIMIT);
        registry.register(userId, concurrent);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", userId);
        data.put("role", role);
        data.put("connectionId", session.getId());
        data.put("serverTime", System.currentTimeMillis());
        sender.send(concurrent, WsEvent.of("connected", data));

        log.info("工作台 WebSocket 已连接：userId={}, role={}, 当前在线 {}/{} 人/连接",
                userId, role, registry.onlineUsers(), registry.onlineSessions());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String payload = message.getPayload();
        if (payload == null || payload.isBlank()) {
            return;
        }
        String type = parseType(payload);
        WebSocketSession target = decoratedOf(session);
        if ("ping".equals(type)) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("serverTime", System.currentTimeMillis());
            sender.send(target, WsEvent.of("pong", data));
            return;
        }
        // 其他上行消息暂不支持，回一个提示但不断开，方便前端调试
        sender.send(target, WsEvent.of("error", Map.of("message", "不支持的消息类型：" + type)));
    }

    /**
     * 取注册表里对应的装饰后 session（原始 session 并发发送会抛 TEXT_PARTIAL_WRITING）
     */
    private WebSocketSession decoratedOf(WebSocketSession raw) {
        Long userId = (Long) raw.getAttributes().get(WsHandshakeInterceptor.ATTR_USER_ID);
        return registry.get(userId).stream()
                .filter(s -> s.getId().equals(raw.getId()))
                .findFirst()
                .orElse(raw);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long userId = (Long) session.getAttributes().get(WsHandshakeInterceptor.ATTR_USER_ID);
        registry.remove(userId, session.getId());
        log.info("工作台 WebSocket 断开：userId={}, code={}, 剩余在线 {}/{} 人/连接",
                userId, status.getCode(), registry.onlineUsers(), registry.onlineSessions());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("WebSocket 传输异常：sessionId={}, err={}", session.getId(), exception.getMessage());
        closeQuietly(session, CloseStatus.SERVER_ERROR);
    }

    private String parseType(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            return node == null ? "" : node.path("type").asText("");
        } catch (Exception e) {
            return "";
        }
    }

    private void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (Exception ignored) {
            // 关闭失败无补救意义
        }
    }
}
