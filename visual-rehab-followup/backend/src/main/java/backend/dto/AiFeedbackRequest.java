package backend.dto;

import lombok.Data;

/**
 * AI 回答反馈（点赞 / 点踩）
 */
@Data
public class AiFeedbackRequest {

    /** 1-有帮助 -1-没帮助 */
    private Integer rating;

    /** 逗号分隔标签：答非所问,信息过时,不够具体,引用不对 */
    private String tags;

    private String remark;
}
