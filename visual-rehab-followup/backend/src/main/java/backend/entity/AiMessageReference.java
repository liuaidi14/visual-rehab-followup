package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 回复的知识引用明细（落库，刷新会话后仍可恢复）
 */
@Data
@TableName("ai_message_references")
public class AiMessageReference {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long messageId;

    private Long chunkId;

    /** 回复中的引用编号 [n]；未被引用为空 */
    private Integer citeIndex;

    private BigDecimal score;

    private String title;

    private String sourceTitle;

    private String snippet;

    /** 1-模型实际引用 0-仅召回 */
    private Integer cited;

    /** dense / lexical / rewrite / rerank */
    private String origin;

    private LocalDateTime createTime;
}
