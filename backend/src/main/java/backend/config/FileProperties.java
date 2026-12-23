package backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "file.storage")
public class FileProperties {
    /** 存储类型：local / oss */
    private String type = "local";
    /** 本地存储根目录 */
    private String localPath = "./uploads";
    /** 本地访问路径前缀 */
    private String accessPrefix = "/files";
    /** 单文件大小上限（字节），默认 20MB */
    private long maxSize = 20 * 1024 * 1024L;
}
