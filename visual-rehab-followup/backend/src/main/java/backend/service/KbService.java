package backend.service;

import backend.dto.KbChunkVO;
import backend.dto.PageResult;
import backend.entity.KbDocument;

import java.util.List;
import java.util.Map;

/**
 * RAG 知识库管理：JSONL 导入、向量同步、重建索引、启停与分页
 */
public interface KbService {

    /** 导入 JSONL（按 doc_code / chunk_no upsert），有向量库时同步 embedding */
    Map<String, Object> importJsonl(String jsonl);

    /** 清空向量表并全量重嵌启用中的 chunk */
    Map<String, Object> reindexAll();

    List<KbDocument> listDocs();

    PageResult<KbChunkVO> pageChunks(Integer pageNum, Integer pageSize, String keyword,
                                     String docCode, Integer vectorStatus, Integer enabled);

    void toggleChunk(Long id);

    void deleteDoc(Long id);

    long countAll();

    long countEnabled();
}
