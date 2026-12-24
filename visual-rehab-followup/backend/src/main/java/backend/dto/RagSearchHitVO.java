package backend.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 单条检索命中（评测与管理端调试）
 */
@Data
public class RagSearchHitVO {

    private Long chunkId;
    private String qaCode;
    private String chunkType;
    private String question;
    private String content;
    private String evidence;
    private String sourceTitle;
    private String stage;
    private String intent;
    private Double score;
    private Double denseScore;
    private Double lexicalScore;
    private Double rerankScore;
    private String origin;
    private Integer denseRank;
    private Integer lexicalRank;
    private Integer rewriteRank;
    private Integer rerankRank;
}
