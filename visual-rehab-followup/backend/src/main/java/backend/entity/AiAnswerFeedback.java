package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 回答的用户反馈（点赞/点踩）
 */
@Data
@TableName("ai_answer_feedback")
public class AiAnswerFeedback {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long messageId;

    private Long userId;

    /** 1-有帮助 -1-没帮助 */
    private Integer rating;

    private String tags;

    private String remark;

    private LocalDateTime createTime;
}
