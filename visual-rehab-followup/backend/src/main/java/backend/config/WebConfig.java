package backend.config;

import backend.interceptor.JwtInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Autowired
    private JwtInterceptor jwtInterceptor;

    @Autowired
    private FileProperties fileProperties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(
                        "/user/login",
                        // 注册不再公开：员工建档走「系统管理 → 账号管理」，接口本身只允许管理员调用
                        // WebSocket 握手自己带 token（浏览器无法在握手时设置请求头），鉴权在握手拦截器里做
                        "/ws/**",
                        fileProperties.getAccessPrefix() + "/**",
                        "/doc.html",
                        "/webjars/**",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-resources/**",
                        "/favicon.ico",
                        "/error"
                );
    }

    /**
     * 本地存储文件的静态访问映射：/files/** -> ./uploads/
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Paths.get(fileProperties.getLocalPath())
                .toAbsolutePath().normalize().toUri().toString();
        registry.addResourceHandler(fileProperties.getAccessPrefix() + "/**")
                .addResourceLocations(location);
    }
}
