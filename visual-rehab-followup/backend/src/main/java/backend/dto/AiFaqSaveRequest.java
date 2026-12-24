package backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 知识库 FAQ 保存请求
 */
@Data
public class AiFaqSaveRequest {

    @Schema(description = "分类：1-训练方案 2-用眼生活 3-心理与家庭 4-事务办理")
    private Integer category;

    @Schema(description = "标准问题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String question;

    @Schema(description = "关键词，逗号分隔")
    private String keywords;

    @Schema(description = "标准答案", requiredMode = Schema.RequiredMode.REQUIRED)
    private String answer;

    private Integer priority;

    /** 1-启用 0-停用 */
    private Integer status;
}
