package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 知识库 FAQ
 */
@Data
@TableName("ai_faqs")
public class AiFaq {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 1-训练方案，2-用眼生活，3-心理与家庭，4-事务办理 */
    private Integer category;

    private String question;

    /** 逗号分隔关键词 */
    private String keywords;

    private String answer;

    private Integer priority;

    private Integer hitCount;

    /** 1-启用，0-停用 */
    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
