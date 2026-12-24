package backend.dto;

import lombok.Data;

/**
 * RAG 知识库导入请求：JSONL 文本（一行一个 chunk）
 */
@Data
public class KbImportRequest {

    private String jsonl;
}
