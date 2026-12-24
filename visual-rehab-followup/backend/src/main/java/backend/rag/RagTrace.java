package backend.rag;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 检索链路轨迹：给 rag_query_logs 与评测报告用
 */
@Data
public class RagTrace {

    private String mode;

    private long retrieveMs;
    private long rewriteMs;
    private long rerankMs;

    private Double denseTopScore;
    private Double lexicalTopScore;
    private Double finalTopScore;

    @Data
    public static class RewriteHit {
        private boolean triggered;
        private List<String> queries = new ArrayList<>();
        private long costMs;
    }

    @Data
    public static class RerankTrace {
        private boolean applied;
        private int candidateCount;
        private String error;
    }

    private RewriteHit rewrite = new RewriteHit();
    private RerankTrace rerank = new RerankTrace();

    private boolean degraded;
    private List<String> degradeReasons = new ArrayList<>();

    public void degrade(String reason) {
        this.degraded = true;
        this.degradeReasons.add(reason);
    }
}
