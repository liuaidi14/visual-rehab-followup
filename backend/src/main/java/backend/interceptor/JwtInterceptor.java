package backend.interceptor;

import backend.common.RequireRole;
import backend.common.UserContext;
import backend.config.JwtProperties;
import backend.utils.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class JwtInterceptor implements HandlerInterceptor {

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private JwtProperties jwtProperties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 放行 OPTIONS 预检请求
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String header = request.getHeader(jwtProperties.getHeader());
        if (header == null || !header.startsWith(jwtProperties.getPrefix())) {
            return writeUnauthorized(response, "未登录或token缺失");
        }

        String token = header.substring(jwtProperties.getPrefix().length());
        try {
            if (!jwtUtil.validateToken(token)) {
                throw new RuntimeException("token无效");
            }
            Long userId = jwtUtil.getUserId(token);
            Integer role = jwtUtil.getRole(token);
            UserContext.setUserId(userId);
            UserContext.setRole(role);

            // 角色鉴权
            if (handler instanceof HandlerMethod handlerMethod) {
                RequireRole requireRole = handlerMethod.getMethodAnnotation(RequireRole.class);
                if (requireRole == null) {
                    requireRole = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
                }
                if (requireRole != null && !hasRole(role, requireRole.value())) {
                    return writeForbidden(response);
                }
            }
            return true;
        } catch (Exception e) {
            return writeUnauthorized(response, "token无效或已过期");
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        // 清理线程上下文，防止内存泄漏
        UserContext.clear();
    }

    private boolean hasRole(Integer currentRole, int[] allowedRoles) {
        if (currentRole == null) {
            return false;
        }
        for (int r : allowedRoles) {
            if (r == currentRole) {
                return true;
            }
        }
        return false;
    }

    private boolean writeUnauthorized(HttpServletResponse response, String msg) throws Exception {
        response.setStatus(401);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":401,\"msg\":\"" + msg + "\"}");
        return false;
    }

    private boolean writeForbidden(HttpServletResponse response) throws Exception {
        response.setStatus(403);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":403,\"msg\":\"无权限访问\"}");
        return false;
    }
}
