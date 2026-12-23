package backend.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 传输层：负责把 {@link WsEvent} 序列化后写进 WebSocket。
 *
 * <p>与业务无关，业务侧只调 {@link #sendToUser} / {@link #sendToUsers}。
 * 推送失败只记日志，绝不向上抛 —— 一个浏览器标签卡死不该拖垮预警落库。</p>
 */
@Slf4j
@Component
public class WsSender {

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WsSessionRegistry registry;

    @Autowired
    private WsRelay relay;

    public void send(WebSocketSession session, WsEvent event) {
        if (session == null || event == null) {
            return;
        }
        try {
            if (!session.isOpen()) {
                return;
            }
            String payload = objectMapper.writeValueAsString(event);
            session.sendMessage(new TextMessage(payload));
        } catch (Exception e) {
            log.debug("WebSocket 推送失败：sessionId={}, event={}, err={}",
                    session.getId(), event.getEvent(), e.getMessage());
        }
    }

    /**
     * 推给某个用户的所有在线连接，返回实际发送的连接数
     */
    public int sendToUser(Long userId, WsEvent event) {
        List<WebSocketSession> list = registry.get(userId);
        int sent = 0;
        for (WebSocketSession session : list) {
            send(session, event);
            sent++;
        }
        return sent;
    }

    /**
     * 推给一批用户（自动去重、跳过离线）。
     *
     * <p>开了 Redis 中继时交给中继广播，由各实例自己投递给本机连接；
     * 中继未启用或 Redis 不可用时退回本机直推。</p>
     *
     * @return 中继模式返回目标用户数，本机模式返回实际写入的连接数
     */
    public int sendToUsers(Collection<Long> userIds, WsEvent event) {
        if (userIds == null || userIds.isEmpty()) {
            return 0;
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (Long id : userIds) {
            if (id != null) {
                distinct.add(id);
            }
        }
        if (distinct.isEmpty()) {
            return 0;
        }
        if (relay.publish(distinct, event)) {
            return distinct.size();
        }
        int sent = 0;
        for (Long userId : distinct) {
            sent += sendToUser(userId, event);
        }
        return sent;
    }
}
