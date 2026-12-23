package backend.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 跨实例推送中继。
 *
 * <p>WebSocket 连接是有状态的 —— 用户的浏览器连在 A 机器上，而危机预警可能是 B 机器
 * 在处理请求时产生的。没这层中继的话，B 机器本地找不到这个 session，消息就丢了。</p>
 *
 * <p>做法：发消息时统一扔进 Redis 频道 {@code ws:workbench}，每台机器都订阅这个频道，
 * 收到后只投递给“连在自己机器上”的 session。因为每台机器都会收到同一条广播，
 * 所以发布方不需要再本地发一次，天然做到每端恰好一次。</p>
 *
 * <p>默认关闭（单机部署没必要多一跳）。多实例时设 {@code WS_RELAY_ENABLED=true}。</p>
 */
@Slf4j
@Component
public class WsRelay implements MessageListener {

    public static final String CHANNEL = "ws:workbench";

    private static final int MAX_USER_IDS = 500;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ObjectProvider<WsSender> senderProvider;

    @Value("${ws.relay.enabled:false}")
    private boolean enabled;

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 广播给所有实例
     *
     * @return true 表示已经发到 Redis，调用方不要再本地发；
     *         false 表示未启用或发送失败，调用方应退回本地直接推送
     */
    public boolean publish(Collection<Long> userIds, WsEvent event) {
        if (!enabled) {
            return false;
        }
        if (userIds == null || userIds.isEmpty() || event == null) {
            return true;
        }
        try {
            Set<Long> distinct = new LinkedHashSet<>();
            for (Long id : userIds) {
                if (id != null) {
                    distinct.add(id);
                }
                if (distinct.size() >= MAX_USER_IDS) {
                    break;
                }
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("userIds", new ArrayList<>(distinct));
            payload.put("event", event);
            redisTemplate.convertAndSend(CHANNEL, objectMapper.writeValueAsString(payload));
            return true;
        } catch (Exception e) {
            // Redis 挂了不能让实时提醒彻底消失，降级成本机直推
            log.warn("Redis 推送中继失败，降级为单机推送：{}", e.getMessage());
            return false;
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            String body = new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8);
            JsonNode root = objectMapper.readTree(body);
            if (root == null) {
                return;
            }
            WsEvent event = objectMapper.treeToValue(root.path("event"), WsEvent.class);
            if (event == null) {
                return;
            }
            List<Long> userIds = new ArrayList<>();
            for (JsonNode node : root.path("userIds")) {
                if (node.canConvertToLong()) {
                    userIds.add(node.asLong());
                }
            }
            WsSender sender = senderProvider.getIfAvailable();
            if (sender == null || userIds.isEmpty()) {
                return;
            }
            // 只投给连在本机的连接；别的机器上的连接由各自的订阅者投递
            for (Long userId : userIds) {
                sender.sendToUser(userId, event);
            }
        } catch (Exception e) {
            log.warn("处理推送中继消息失败：{}", e.getMessage());
        }
    }
}
