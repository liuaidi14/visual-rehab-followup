package backend.rag;

import backend.dto.RagSearchRequest;

/**
 * RAG 检索服务：混合召回（向量 + 关键词）→ RRF → 自适应改写 → 重排 → 阈值拒答
 */
public interface RetrievalService {

    /** 向量链路是否可用（pgvector 已装配且 RAG 开关打开） */
    boolean vectorAvailable();

    /** 执行检索；向量库不可用时不抛异常，返回 hit=false + refuseReason=no_vector */
    RetrievalResult retrieve(String query, RagSearchOptions options);

    default RetrievalResult retrieve(String query) {
        return retrieve(query, RagSearchOptions.builder().build());
    }

    default RetrievalResult retrieve(RagSearchRequest request) {
        return retrieve(request.getQuery(), RagSearchOptions.builder()
                .mode(request.getMode())
                .topK(request.getTopK())
                .minScore(request.getMinScore())
                .patientAgeMonths(request.getPatientAgeMonths())
                .disease(request.getDisease())
                .topic(request.getTopic())
                .build());
    }
}
