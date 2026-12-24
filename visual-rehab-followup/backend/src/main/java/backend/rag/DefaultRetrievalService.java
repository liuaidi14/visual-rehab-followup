package backend.rag;

import backend.ai.TopicClassifier;
import backend.config.AiProperties;
import backend.entity.KbChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 混合检索编排（论文 §检索策略）：
 * <pre>
 * query
 *  ① dense  ：PgVectorStore.similaritySearch(topK=recall-k, threshold=recall-floor)
 *  ② lexical：全量 kb_chunks 二元组覆盖率 + 标准问重合（LexicalSearcher）
 *  ③ rewrite：仅 hybrid_rewrite / full 且 denseTopScore &lt; trigger-score 时触发，多查询各自向量召回
 *  ④ RRF    ：score = Σ w_i / (60 + rank_i)（dense 1.0 / lexical 0.8 / rewrite 0.7），归一化
 *  ⑤ prior  ：患儿月龄落在片段适用区间 +0.03；主诊断命中疾病标签 +0.02；话题=意图 +0.02
 *  ⑥ rerank ：仅 full 且开启，取融合前 candidate-k 送 gte-rerank-v2，按 relevance_score 重排
 *  ⑦ 阈值   ：最终最高分 &lt; min-score → 拒答
 * </pre>
 * mode 可逐级关闭，供 rag_eval 做消融：dense / lexical / hybrid / hybrid_rewrite / full。
 */
@Service
public class DefaultRetrievalService implements RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(DefaultRetrievalService.class);

    private static final int RRF_K = 60;
    private static final double W_DENSE = 1.0;
    private static final double W_LEXICAL = 0.8;
    private static final double W_REWRITE = 0.7;

    @Autowired(required = false)
    private VectorStore kbVectorStore;

    @Autowired
    private AiProperties aiProperties;

    @Autowired
    private LexicalSearcher lexicalSearcher;

    @Autowired
    private QueryRewriter queryRewriter;

    @Autowired
    private RerankClient rerankClient;

    @Autowired
    private TopicClassifier topicClassifier;

    @Override
    public boolean vectorAvailable() {
        return kbVectorStore != null && aiProperties.ragOnline();
    }

    @Override
    public RetrievalResult retrieve(String query, RagSearchOptions options) {
        RagTrace trace = new RagTrace();
        String mode = normalizeMode(options == null ? null : options.getMode());
        trace.setMode(mode);
        AiProperties.Rag rag = aiProperties.getRag();
        int recallK = options != null && options.getRecallK() != null ? options.getRecallK() : rag.getRecallK();
        int topK = options != null && options.getTopK() != null ? options.getTopK() : rag.getTopK();
        double minScore = options != null && options.getMinScore() != null ? options.getMinScore() : rag.getMinScore();
        double floor = Math.min(rag.getRecallFloor(), Math.max(0.0, minScore - 0.15));

        boolean useDense = !"lexical".equals(mode);
        boolean useLexical = !"dense".equals(mode);
        boolean useRewriteMode = "hybrid_rewrite".equals(mode) || "full".equals(mode);

        if (useDense && !vectorAvailable()) {
            trace.degrade("no_vector");
            return new RetrievalResult(List.of(), trace, false, "no_vector");
        }
        if (query == null || query.isBlank()) {
            return new RetrievalResult(List.of(), trace, false, "none");
        }

        long t0 = System.nanoTime();
        Map<Long, RetrievedChunk> pool = new LinkedHashMap<>();
        List<RetrievedChunk> denseList = List.of();
        if (useDense) {
            try {
                denseList = denseSearch(query, recallK, floor);
            } catch (Exception e) {
                log.warn("向量检索失败，降级为关键词通道：{}", e.getMessage());
                trace.degrade("dense_error");
                denseList = List.of();
            }
            for (int i = 0; i < denseList.size(); i++) {
                RetrievedChunk c = denseList.get(i);
                c.setDenseRank(i + 1);
                pool.put(c.getChunkId(), c);
            }
        }
        if (denseList.isEmpty() && useDense) {
            trace.degrade("dense_empty");
        }
        trace.setDenseTopScore(denseList.isEmpty() ? null : denseList.get(0).getDenseScore());

        if (useLexical) {
            try {
                List<LexicalSearcher.LexMatch> lexList = lexicalSearcher.search(query, recallK);
                int rank = 0;
                for (LexicalSearcher.LexMatch m : lexList) {
                    rank++;
                    RetrievedChunk target = pool.get(m.chunk().getId());
                    if (target == null) {
                        target = fromChunk(m.chunk());
                        pool.put(target.getChunkId(), target);
                    }
                    target.setLexicalScore(round4(m.score()));
                    target.setLexicalRank(rank);
                    target.getOrigins().add("lexical");
                    if (m.chunk().getQuestion() != null && target.getQuestion() == null) {
                        target.setQuestion(m.chunk().getQuestion());
                    }
                }
            } catch (Exception e) {
                log.warn("关键词通道失败：{}", e.getMessage());
                trace.degrade("lexical_error");
            }
        }

        // ③ 自适应查询改写（低置信才触发）
        if (useRewriteMode && rag.getRewrite().isEnabled() && queryRewriter.available()) {
            Double denseTop = trace.getDenseTopScore();
            if (denseTop == null || denseTop < rag.getRewrite().getTriggerScore()) {
                trace.getRewrite().setTriggered(true);
                long r0 = System.nanoTime();
                List<String> rewritten = queryRewriter.rewrite(query, rag.getRewrite().getMaxQueries());
                trace.getRewrite().setQueries(rewritten);
                for (String q2 : rewritten) {
                    try {
                        List<RetrievedChunk> extra = denseSearch(q2, recallK, floor);
                        for (int i = 0; i < extra.size(); i++) {
                            RetrievedChunk c = extra.get(i);
                            RetrievedChunk target = pool.get(c.getChunkId());
                            if (target == null) {
                                c.setDenseRank(null);
                                c.getOrigins().remove("dense");
                                c.getOrigins().add("rewrite");
                                target = c;
                                pool.put(target.getChunkId(), target);
                            }
                            if (target.getRewriteRank() == null || i + 1 < target.getRewriteRank()) {
                                target.setRewriteRank(i + 1);
                            }
                            double dm = target.getDenseScore() == null ? 0 : target.getDenseScore();
                            if (c.getDenseScore() != null && c.getDenseScore() > dm) {
                                target.setDenseScore(c.getDenseScore());
                            }
                            if (!target.getOrigins().contains("rewrite")) {
                                target.getOrigins().add("rewrite");
                            }
                        }
                    } catch (Exception e) {
                        log.warn("改写查询检索失败，跳过该路：{}", e.getMessage());
                        trace.degrade("rewrite_dense_error");
                    }
                }
                trace.getRewrite().setCostMs(ms(r0));
            }
        }

        if (pool.isEmpty()) {
            trace.setRetrieveMs(ms(t0));
            trace.setFinalTopScore(null);
            return new RetrievalResult(List.of(), trace, false, "none");
        }

        // ④ RRF 计算 + ⑤ 各模式融合分数 + 元数据先验
        Map<Long, Double> rrfMap = new LinkedHashMap<>();
        double maxRrf = 0;
        for (RetrievedChunk c : pool.values()) {
            double rrf = 0;
            if (c.getDenseRank() != null) {
                rrf += W_DENSE / (RRF_K + c.getDenseRank());
            }
            if (c.getLexicalRank() != null) {
                rrf += W_LEXICAL / (RRF_K + c.getLexicalRank());
            }
            if (c.getRewriteRank() != null) {
                rrf += W_REWRITE / (RRF_K + c.getRewriteRank());
            }
            rrfMap.put(c.getChunkId(), rrf);
            maxRrf = Math.max(maxRrf, rrf);
        }
        for (RetrievedChunk c : pool.values()) {
            double dense = c.getDenseScore() == null ? 0 : c.getDenseScore();
            double lex = c.getLexicalScore() == null ? 0 : c.getLexicalScore();
            double rrfN = maxRrf > 0 ? rrfMap.getOrDefault(c.getChunkId(), 0d) / maxRrf : 0d;
            double s;
            switch (mode) {
                case "dense" -> s = dense;
                case "lexical" -> s = lex;
                case "hybrid" -> s = 0.75 * dense + 0.25 * lex + 0.10 * rrfN;
                default -> s = 0.72 * dense + 0.20 * lex + 0.08 * rrfN
                        + (c.getRewriteRank() != null ? 0.05 : 0);
            }
            s += priorBonus(c, options);
            c.setScore(round4(Math.min(1.0, s)));
            c.setOrigin(pickOrigin(c));
            if (c.getOrigins().isEmpty()) {
                c.getOrigins().add(c.getOrigin());
            }
        }

        List<RetrievedChunk> sorted = new ArrayList<>(pool.values());
        sorted.sort(Comparator.comparingDouble(RetrievedChunk::getScore).reversed()
                .thenComparing(c -> c.getDenseRank() == null ? 999 : c.getDenseRank())
                .thenComparing(c -> c.getChunkId() == null ? 0L : c.getChunkId()));
        trace.setRetrieveMs(ms(t0));

        // ⑥ 重排（仅 full 且开启）
        if ("full".equals(mode) && rag.getRerank().isEnabled() && rerankClient.available()) {
            int cand = Math.min(rag.getRerank().getCandidateK(), sorted.size());
            List<RetrievedChunk> head = new ArrayList<>(sorted.subList(0, cand));
            List<String> docs = new ArrayList<>();
            for (RetrievedChunk c : head) {
                docs.add(c.promptText(300));
            }
            long rr0 = System.nanoTime();
            trace.getRerank().setCandidateCount(cand);
            List<RerankClient.RerankItem> items = rerankClient.rerank(query, docs, Math.max(topK, rag.getRerank().getTopN()));
            trace.setRerankMs(ms(rr0));
            if (items != null && !items.isEmpty()) {
                trace.getRerank().setApplied(true);
                List<RetrievedChunk> reordered = new ArrayList<>();
                LinkedHashSet<Long> used = new LinkedHashSet<>();
                for (int i = 0; i < items.size(); i++) {
                    RerankClient.RerankItem it = items.get(i);
                    if (it.index() < 0 || it.index() >= head.size()) {
                        continue;
                    }
                    RetrievedChunk c = head.get(it.index());
                    if (used.contains(c.getChunkId())) {
                        continue;
                    }
                    used.add(c.getChunkId());
                    c.setRerankScore(round4(it.score()));
                    c.setRerankRank(i + 1);
                    if (!c.getOrigins().contains("rerank")) {
                        c.getOrigins().add("rerank");
                    }
                    reordered.add(c);
                }
                for (RetrievedChunk c : head) {
                    if (!used.contains(c.getChunkId())) {
                        reordered.add(c);
                    }
                }
                for (RetrievedChunk c : sorted.subList(cand, sorted.size())) {
                    reordered.add(c);
                }
                sorted = reordered;
            } else {
                trace.degrade("rerank_failed");
            }
        }

        // ⑦ 阈值判定
        int n = Math.min(topK, sorted.size());
        List<RetrievedChunk> top = new ArrayList<>(sorted.subList(0, n));
        double best = top.isEmpty() ? 0d : top.get(0).getScore();
        trace.setFinalTopScore(round4(best));
        if (top.isEmpty() || best < minScore) {
            return new RetrievalResult(List.of(), trace, false, top.isEmpty() ? "none" : "below_threshold");
        }
        List<RetrievedChunk> kept = new ArrayList<>();
        for (RetrievedChunk c : top) {
            if (c.getScore() >= minScore || kept.isEmpty()) {
                kept.add(c);
            }
        }
        return new RetrievalResult(kept, trace, true, null);
    }

    private List<RetrievedChunk> denseSearch(String query, int k, double threshold) {
        List<Document> docs = kbVectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(Math.max(1, k))
                .similarityThreshold(threshold)
                .build());
        List<RetrievedChunk> out = new ArrayList<>();
        if (docs == null) {
            return out;
        }
        for (Document d : docs) {
            Map<String, Object> m = d.getMetadata() == null ? Map.of() : d.getMetadata();
            Long chunkId = longVal(m, "chunkId");
            if (chunkId == null) {
                continue;
            }
            double score = d.getScore() == null ? 0d : d.getScore();
            RetrievedChunk c = RetrievedChunk.builder()
                    .chunkId(chunkId)
                    .qaCode(str(m, "qaCode"))
                    .chunkType(str(m, "chunkType"))
                    .question(str(m, "question"))
                    .content(d.getText())
                    .evidence(str(m, "evidence"))
                    .sourceTitle(str(m, "sourceTitle"))
                    .sourceUrl(str(m, "sourceUrl"))
                    .stage(str(m, "stage"))
                    .ageMinMonths(intVal(m, "ageMinMonths"))
                    .ageMaxMonths(intVal(m, "ageMaxMonths"))
                    .diseaseTags(str(m, "diseaseTags"))
                    .intent(str(m, "intent"))
                    .denseScore(round4(score))
                    .score(round4(score))
                    .origin("dense")
                    .origins(new ArrayList<>(List.of("dense")))
                    .build();
            out.add(c);
        }
        out.sort(Comparator.comparingDouble((RetrievedChunk c) -> c.getDenseScore() == null ? 0 : c.getDenseScore()).reversed());
        return out;
    }

    private RetrievedChunk fromChunk(KbChunk c) {
        RetrievedChunk rc = RetrievedChunk.builder()
                .chunkId(c.getId())
                .qaCode(c.getQaCode())
                .chunkType(c.getChunkType())
                .question(c.getQuestion())
                .content(c.getContent())
                .evidence(c.getEvidence())
                .sourceTitle(c.getSourceTitle())
                .sourceUrl(c.getSourceUrl())
                .stage(c.getStage())
                .ageMinMonths(c.getAgeMinMonths())
                .ageMaxMonths(c.getAgeMaxMonths())
                .diseaseTags(c.getDiseaseTags())
                .intent(c.getIntent())
                .origins(new ArrayList<>())
                .build();
        return rc;
    }

    private double priorBonus(RetrievedChunk c, RagSearchOptions options) {
        if (options == null) {
            return 0;
        }
        double bonus = 0;
        Integer age = options.getPatientAgeMonths();
        if (age != null && c.getAgeMinMonths() != null && c.getAgeMaxMonths() != null
                && age >= c.getAgeMinMonths() && age <= c.getAgeMaxMonths()) {
            bonus += 0.03;
        }
        String disease = options.getDisease();
        if (disease != null && !disease.isBlank() && c.getDiseaseTags() != null && !c.getDiseaseTags().isBlank()) {
            for (String tag : c.getDiseaseTags().split("[,，]")) {
                String t = tag.trim();
                if (!t.isEmpty() && (disease.contains(t) || t.contains(disease))) {
                    bonus += 0.02;
                    break;
                }
            }
        }
        if (options.getTopic() != null && c.getIntent() != null) {
            String topicName = topicClassifier.topicName(options.getTopic());
            if (topicName != null && topicName.equals(c.getIntent().trim())) {
                bonus += 0.02;
            }
        }
        return bonus;
    }

    private String pickOrigin(RetrievedChunk c) {
        if (c.getDenseRank() != null) {
            return "dense";
        }
        if (c.getRewriteRank() != null) {
            return "rewrite";
        }
        if (c.getLexicalRank() != null) {
            return "lexical";
        }
        return "dense";
    }

    private String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return "hybrid";
        }
        String m = mode.trim().toLowerCase();
        return switch (m) {
            case "dense", "lexical", "hybrid", "hybrid_rewrite", "full" -> m;
            default -> "hybrid";
        };
    }

    private static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? null : String.valueOf(v);
    }

    private static Long longVal(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer intVal(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return null;
        }
        try {
            return (int) Double.parseDouble(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double round4(double v) {
        return Math.round(v * 10000d) / 10000d;
    }

    private static long ms(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
