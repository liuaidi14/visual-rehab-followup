package backend.config;

import backend.ws.WsRelay;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * 只有在 {@code ws.relay.enabled=true} 时才建立 Redis 订阅，
 * 单机部署不额外占用一个 Redis 连接。
 */
@Configuration
@ConditionalOnProperty(name = "ws.relay.enabled", havingValue = "true")
public class WsRelayConfig {

    @Autowired
    private WsRelay wsRelay;

    @Bean
    public RedisMessageListenerContainer wsRelayContainer(RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(wsRelay, new ChannelTopic(WsRelay.CHANNEL));
        return container;
    }
}
