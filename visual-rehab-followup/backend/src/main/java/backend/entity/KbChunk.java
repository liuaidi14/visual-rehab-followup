package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * RAG 知识块（MySQL 保存源文本与元数据；向量在 PostgreSQL/pgvector）
 */
@Data
@TableName("kb_chunks")
public class KbChunk {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long docId;

    private Integer chunkNo;

    /** qa / paragraph */
    private String chunkType;

    /** 评测与引用编号：N01.. / FAQ-01.. */
    private String qaCode;

    /** 来源为平台 FAQ 时对应 ai_faqs.id */
    private Long faqId;

    private String question;

    private String content;

    private String evidence;

    private String stage;

    private String ageRange;

    private Integer ageMinMonths;

    private Integer ageMaxMonths;

    private String intent;

    private String riskHint;

    /** 逗号分隔：弱视,近视,斜视,... */
    private String diseaseTags;

    private String sourceTitle;

    private String sourceUrl;

    /** 1-参与检索 0-停用 */
    private Integer enabled;

    /** 0-未入向量库 1-已入向量库 2-待更新 */
    private Integer vectorStatus;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
