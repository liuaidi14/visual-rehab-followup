package backend.rag;

import java.util.List;

/**
 * Cross-Encoder 重排客户端（DashScope gte-rerank）
 */
public interface RerankClient {

    record RerankItem(int index, double score) {
    }

    boolean available();

    /**
     * @param query   原始查询
     * @param docs    候选文档文本（下标即 index）
     * @param topN    保留数量
     * @return 按相关度降序的结果；失败或不可用返回空列表
     */
    List<RerankItem> rerank(String query, List<String> docs, int topN);
}
