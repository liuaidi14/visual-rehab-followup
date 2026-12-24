package backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * pgvector 向量库配置（PostgreSQL 独立数据源，不占用 MySQL 主数据源）
 */
@Data
@Component
@ConfigurationProperties(prefix = "kb.vector")
public class KbVectorProperties {

    /** 是否启用向量检索（需先 docker compose up -d 起 pgvector） */
    private boolean enabled = false;

    private String jdbcUrl = "jdbc:postgresql://127.0.0.1:5432/rehab_kb";

    private String username = "kb";

    private String password = "";

    private String tableName = "kb_vector_store";

    private int dimensions = 1024;

    /** 启动时自动建表/建扩展（vector、hstore、uuid-ossp） */
    private boolean initializeSchema = true;
}
