package backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 知识库检索调试/评测请求（管理员）
 */
@Data
public class RagSearchRequest {

    @Schema(description = "查询文本", requiredMode = Schema.RequiredMode.REQUIRED)
    private String query;

    /** dense / lexical / hybrid / hybrid_rewrite / full */
    private String mode;

    private Integer topK;

    private Double minScore;

    private Integer patientAgeMonths;

    private String disease;

    private Integer topic;
}
