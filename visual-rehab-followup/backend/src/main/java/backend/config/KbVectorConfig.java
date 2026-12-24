package backend.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.retry.RetryUtils;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Spring AI RAG 基础设施：OpenAiEmbeddingModel（DashScope 兼容端点）+ PgVectorStore。
 *
 * <p>两个刻意的设计：</p>
 * <ol>
 *   <li><b>不注册 DataSource Bean</b>：pgvector 的 DataSource 在方法内临时构造，
 *       否则 Spring Boot 会认为已有 DataSource 而放弃创建 MySQL 主数据源，MyBatis-Plus 直接崩；</li>
 *   <li><b>只在 kb.vector.enabled=true 且配置了 ai.api-key 时装配</b>：本机没有 Docker/PG 时
 *       保持 false，应用照常启动，RAG 自动降级到关键词 FAQ 链路。</li>
 * </ol>
 */
@Configuration
@ConditionalOnExpression("${kb.vector.enabled:false} && '${ai.api-key:}'.trim().length() > 0")
public class KbVectorConfig {

    private static final Logger log = LoggerFactory.getLogger(KbVectorConfig.class);

    @Bean
    public EmbeddingModel kbEmbeddingModel(AiProperties aiProperties, KbVectorProperties props) {
        String baseUrl = trimTrailingSlash(aiProperties.getBaseUrl());
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(aiProperties.getApiKey().trim())
                .completionsPath("/chat/completions")
                .embeddingsPath("/embeddings")
                .build();
        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .model(aiProperties.getRag().getEmbeddingModel())
                .dimensions(aiProperties.getRag().getEmbeddingDimensions())
                .build();
        return new OpenAiEmbeddingModel(api, MetadataMode.EMBED, options, RetryUtils.DEFAULT_RETRY_TEMPLATE);
    }

    @Bean
    public VectorStore kbVectorStore(EmbeddingModel kbEmbeddingModel, KbVectorProperties props) {
        try {
            // 非 Bean 的独立 DataSource：只给向量库用，避免顶掉 MySQL 主数据源自动配置
            DriverManagerDataSource ds = new DriverManagerDataSource();
            ds.setDriverClassName("org.postgresql.Driver");
            ds.setUrl(props.getJdbcUrl());
            ds.setUsername(props.getUsername());
            ds.setPassword(props.getPassword());
            JdbcTemplate jdbcTemplate = new JdbcTemplate(ds);
            // 启动即探活，PG 没起时尽早给清晰提示
            jdbcTemplate.queryForObject("select 1", Integer.class);

            PgVectorStore store = PgVectorStore.builder(jdbcTemplate, kbEmbeddingModel)
                    .schemaName("public")
                    .vectorTableName(props.getTableName())
                    .dimensions(props.getDimensions())
                    .distanceType(PgVectorStore.PgDistanceType.COSINE_DISTANCE)
                    .indexType(PgVectorStore.PgIndexType.HNSW)
                    .initializeSchema(props.isInitializeSchema())
                    .maxDocumentBatchSize(1000)
                    .build();
            log.info("pgvector 向量库已就绪：{}，表 {}，维度 {}",
                    props.getJdbcUrl(), props.getTableName(), props.getDimensions());
            return store;
        } catch (Exception e) {
            throw new IllegalStateException("pgvector 初始化失败：请先在仓库根目录执行 docker compose up -d，"
                    + "并确认 PostgreSQL 已启用 vector/hstore/uuid-ossp 扩展；"
                    + "若暂时不用 RAG，请设置 KB_VECTOR_ENABLED=false。原因：" + e.getMessage(), e);
        }
    }

    private String trimTrailingSlash(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        String s = url.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
