package backend.rag;

import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 检索片段：向量相似度、关键词通道、改写通道与重排后的统一结构
 */
@Data
@Builder
public class RetrievedChunk {

    private Long chunkId;
    private String qaCode;
    private String chunkType;
    private String question;
    private String content;
    private String evidence;
    private String sourceTitle;
    private String sourceUrl;
    private String stage;
    private Integer ageMinMonths;
    private Integer ageMaxMonths;
    private String diseaseTags;
    private String intent;

    /** 融合后的最终分数（0-1），阈值判定与排序主依据 */
    private double score;

    /** 主来源通道：dense / lexical / rewrite */
    private String origin;

    @Builder.Default
    private List<String> origins = new ArrayList<>();

    private Double denseScore;
    private Double lexicalScore;
    private Double rerankScore;

    private Integer denseRank;
    private Integer lexicalRank;
    private Integer rewriteRank;
    private Integer rerankRank;

    /** 送 prompt 的截断文本 */
    public String promptText(int maxChars) {
        String text = content == null ? "" : content.replace('\n', ' ').trim();
        if (maxChars > 0 && text.length() > maxChars) {
            text = text.substring(0, maxChars) + "……";
        }
        return text;
    }
}
