package backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {
    /** 签名密钥（HS256 需至少 32 字节） */
    private String secret = "rehab-followup-system-default-secret-key-2026";
    /** token 过期时间（毫秒），默认 7 天 */
    private long expiration = 7 * 24 * 60 * 60 * 1000L;
    /** token 请求头名称 */
    private String header = "Authorization";
    /** token 前缀 */
    private String prefix = "Bearer ";
}
