package backend.dto;

import lombok.Data;

/**
 * 知识库查询条件
 */
@Data
public class AiFaqQueryRequest {

    private Integer pageNum = 1;
    private Integer pageSize = 10;

    /** 分类：1-训练方案 2-用眼生活 3-心理与家庭 4-事务办理 */
    private Integer category;

    /** 1-启用 0-停用 */
    private Integer status;

    /** 问题/关键词模糊搜索 */
    private String keyword;
}
