package backend.dto;

import lombok.Data;

/**
 * 回答引用的知识片段（检索依据）
 */
@Data
public class CitationVO {

    private Long chunkId;

    /** 回复中的引用编号 [n] */
    private Integer citeIndex;

    private String title;

    private String sourceTitle;

    /** 片段摘要（入库与历史回显用） */
    private String snippet;

    private Double score;

    /** dense / lexical / rewrite / rerank */
    private String origin;

    /** 模型是否实际引用 */
    private Boolean cited;
}
