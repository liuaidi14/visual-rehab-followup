package backend.rag;

import backend.service.KbService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.nio.charset.StandardCharsets;

/**
 * 启动时若 kb_chunks 为空且 classpath 有 corpus/kb_seed.jsonl，自动导入知识库。
 * 无向量库（本机没起 PG / 没 Key）时只写 MySQL，之后在 Docker 机器上重建索引即可补向量。
 */
@Component
public class CorpusBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CorpusBootstrap.class);
    private static final String SEED_PATH = "corpus/kb_seed.jsonl";

    @Autowired
    private KbService kbService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (kbService.countAll() > 0) {
                return;
            }
            ClassPathResource resource = new ClassPathResource(SEED_PATH);
            if (!resource.exists()) {
                log.warn("未找到 {}，跳过知识库初始化", SEED_PATH);
                return;
            }
            String jsonl = StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
            var result = kbService.importJsonl(jsonl);
            log.info("知识库首次初始化完成：{}", result);
        } catch (Exception e) {
            log.warn("知识库初始化失败（不影响启动，可稍后在后台手动导入）：{}", e.getMessage());
        }
    }
}
