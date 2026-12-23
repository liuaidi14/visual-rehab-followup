package backend.config;

import backend.ws.WorkbenchWsHandler;
import backend.ws.WsHandshakeInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket 注册。
 *
 * <p>只用原生 WebSocket，没上 STOMP/SockJS：一是少一个客户端依赖，
 * 二是服务端推送是单向的，不需要 STOMP 那套订阅路由。</p>
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    @Autowired
    private WorkbenchWsHandler workbenchWsHandler;

    @Autowired
    private WsHandshakeInterceptor wsHandshakeInterceptor;

    /** 生产建议收窄为前端域名，多个用逗号分隔；默认 * 方便本地联调 */
    @Value("${ws.allowed-origins:*}")
    private String allowedOrigins;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(workbenchWsHandler, "/ws/workbench")
                .addInterceptors(wsHandshakeInterceptor)
                .setAllowedOriginPatterns(allowedOrigins.split(","));
    }
}
