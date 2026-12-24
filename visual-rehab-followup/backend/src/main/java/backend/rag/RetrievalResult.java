package backend.rag;

import java.util.List;

/**
 * 一次检索的最终结果
 */
public record RetrievalResult(List<RetrievedChunk> chunks, RagTrace trace, boolean hit, String refuseReason) {

    public double topScore() {
        return chunks == null || chunks.isEmpty() ? 0d : chunks.get(0).getScore();
    }
}
