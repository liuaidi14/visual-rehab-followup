package backend.ws;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket 在线会话注册表。
 *
 * <p>一个用户可能同时开多个标签页或 PC + 手机，所以按 userId -> sessionId -> session 的两级结构存，
 * 推送时对该用户的所有连接都发一份。</p>
 *
 * <p>这里存的是 {@link org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator}，
 * 不是原始 session —— 原始 session 并发 sendMessage 会抛
 * "TEXT_PARTIAL_WRITING"，装饰器内部加了发送锁。</p>
 */
@Slf4j
@Component
public class WsSessionRegistry {

    private final Map<Long, Map<String, WebSocketSession>> sessions = new ConcurrentHashMap<>();

    public void register(Long userId, WebSocketSession session) {
        if (userId == null || session == null) {
            return;
        }
        sessions.computeIfAbsent(userId, k -> new ConcurrentHashMap<>())
                .put(session.getId(), session);
        log.debug("WebSocket 上线：userId={}, sessionId={}, 该用户连接数={}",
                userId, session.getId(), sessions.get(userId).size());
    }

    public void remove(Long userId, String sessionId) {
        if (userId == null || sessionId == null) {
            return;
        }
        Map<String, WebSocketSession> userSessions = sessions.get(userId);
        if (userSessions == null) {
            return;
        }
        userSessions.remove(sessionId);
        if (userSessions.isEmpty()) {
            // 用 remove(key, value) 两参数版本，避免并发下把刚注册进来的新连接整组删掉
            sessions.remove(userId, userSessions);
        }
    }

    /**
     * 某个用户的全部在线连接
     */
    public List<WebSocketSession> get(Long userId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        Map<String, WebSocketSession> userSessions = sessions.get(userId);
        if (userSessions == null || userSessions.isEmpty()) {
            return Collections.emptyList();
        }
        return new ArrayList<>(userSessions.values());
    }

    public boolean isOnline(Long userId) {
        Map<String, WebSocketSession> userSessions = sessions.get(userId);
        return userSessions != null && !userSessions.isEmpty();
    }

    public int onlineUsers() {
        return sessions.size();
    }

    public int onlineSessions() {
        return sessions.values().stream().mapToInt(Map::size).sum();
    }

    public Collection<Long> onlineUserIds() {
        return new ArrayList<>(sessions.keySet());
    }

    public Map<String, Object> stats() {
        Map<String, Object> stat = new LinkedHashMap<>();
        stat.put("onlineUsers", onlineUsers());
        stat.put("onlineSessions", onlineSessions());
        stat.put("userIds", onlineUserIds());
        return stat;
    }

    public void clear() {
        sessions.clear();
    }
}
