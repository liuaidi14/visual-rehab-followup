package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 预警对应的 RAG 干预建议
 */
@Data
public class AlertInterventionVO {

    private Long id;
    private Long alertId;
    private String queryText;
    private String suggestion;
    /** rag / rule */
    private String source;
    private List<Ref> refs = new ArrayList<>();
    private LocalDateTime createTime;

    @Data
    public static class Ref {
        private Long chunkId;
        private String code;
        private String title;
        private Double score;
    }
}
