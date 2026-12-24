package backend.dto;

import lombok.Data;

/**
 * 量表定义新增/编辑
 */
@Data
public class ScaleSaveRequest {
    private String scaleName;
    private String scaleCode;
    /** 1-视力与屈光 2-训练依从性 3-用眼行为 4-生活质量 5-自定义 */
    private Integer scaleType;
    /** 题目 JSON 字符串 */
    private String questionJson;
    /** 分级规则 JSON：{"ranges":[{"min":0,"max":4,"level":"正常"}]} */
    private String scoreRule;
    private Integer status;
}
