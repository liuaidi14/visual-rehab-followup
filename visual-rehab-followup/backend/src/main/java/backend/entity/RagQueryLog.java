package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * RAG 检索日志：每次检索的候选、分数、耗时与是否拒答，用于评测与知识盲区运营
 */
@Data
@TableName("rag_query_logs")
public class RagQueryLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;

    private Long userMessageId;

    private Long assistantMessageId;

    private String queryText;

    private String rewrittenJson;

    private String mode;

    private BigDecimal denseTopScore;

    private BigDecimal finalTopScore;

    /** 1-命中并生成 0-拒答 */
    private Integer hit;

    private String refuseReason;

    private String candidatesJson;

    private Integer embedMs;

    private Integer rewriteMs;

    private Integer retrieveMs;

    private Integer rerankMs;

    private Integer totalMs;

    private LocalDateTime createTime;
}
