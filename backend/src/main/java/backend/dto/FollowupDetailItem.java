package backend.dto;

import lombok.Data;

/**
 * 随访明细项（逐题）
 */
@Data
public class FollowupDetailItem {
    /** 题目 */
    private String questionItem;
    /** 回答内容 */
    private String answerContent;
    /** 评分 1-5 */
    private Integer answerScore;
}
