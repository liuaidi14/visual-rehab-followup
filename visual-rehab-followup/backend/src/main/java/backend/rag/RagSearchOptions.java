package backend.rag;

import lombok.Builder;
import lombok.Data;

/**
 * 一次检索的入参（支持消融模式、个性化先验）
 */
@Data
@Builder
public class RagSearchOptions {

    /** dense / lexical / hybrid / hybrid_rewrite / full */
    @Builder.Default
    private String mode = "hybrid";

    private Integer topK;

    private Integer recallK;

    private Double minScore;

    /** 患儿月龄（月），用于元数据先验 */
    private Integer patientAgeMonths;

    /** 主诊断文本，用于疾病标签先验 */
    private String disease;

    /** 会话话题（1-4），用于意图先验 */
    private Integer topic;

    public static RagSearchOptions chatDefaults(Integer ageMonths, String disease, Integer topic) {
        return RagSearchOptions.builder()
                .mode("full")
                .patientAgeMonths(ageMonths)
                .disease(disease)
                .topic(topic)
                .build();
    }

    public static RagSearchOptions of(String mode) {
        return RagSearchOptions.builder().mode(mode == null || mode.isBlank() ? "hybrid" : mode).build();
    }
}
