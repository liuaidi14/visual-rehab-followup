package backend.ws;

import backend.entity.User;
import backend.mapper.UserMapper;
import backend.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

/**
 * WebSocket 握手鉴权。
 *
 * <p>浏览器原生的 WebSocket 构造函数不支持自定义请求头，没法像 REST 那样传
 * {@code Authorization: Bearer xxx}，所以 token 走查询参数：</p>
 *
 * <pre>ws://host:8080/ws/workbench?token=eyJhbGciOi...</pre>
 *
 * <p>非浏览器客户端（服务端调用、测试脚本）也可以直接带 Authorization 头，两种都支持。</p>
 *
 * <p>握手阶段就把身份验掉，业务代码里就不用再关心鉴权；验不过直接拒绝升级，
 * 前端拿到的是 401 的握手失败，不会建立连接。</p>
 */
@Slf4j
@Component
public class WsHandshakeInterceptor implements HandshakeInterceptor {

    public static final String ATTR_USER_ID = "userId";
    public static final String ATTR_ROLE = "role";

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private UserMapper userMapper;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String token = resolveToken(request);
        if (token == null || token.isBlank()) {
            log.debug("WebSocket 握手被拒：缺少 token，uri={}", request.getURI());
            return false;
        }
        try {
            Claims claims = jwtUtil.parseToken(token);
            Long userId = Long.valueOf(claims.getSubject());
            Integer role = claims.get("role", Integer.class);

            // token 有效期 7 天，期间账号可能已被禁用或离职，所以连接时再核一次账号状态
            User user = userMapper.selectById(userId);
            if (user == null || user.getAccountStatus() == null || user.getAccountStatus() != 1) {
                log.debug("WebSocket 握手被拒：账号不可用，userId={}", userId);
                return false;
            }

            attributes.put(ATTR_USER_ID, userId);
            attributes.put(ATTR_ROLE, role);
            return true;
        } catch (Exception e) {
            log.debug("WebSocket 握手被拒：token 非法（{}）", e.getMessage());
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // 无需处理
    }

    private String resolveToken(ServerHttpRequest request) {
        if (request instanceof ServletServerHttpRequest servletRequest) {
            String token = servletRequest.getServletRequest().getParameter("token");
            if (token != null && !token.isBlank()) {
                return token;
            }
        }
        String header = request.getHeaders().getFirst("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7);
        }
        return null;
    }
}
