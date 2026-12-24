package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * RAG 知识库文档（源：附件4 问答 / 附件4 原文 / 平台 FAQ）
 */
@Data
@TableName("kb_documents")
public class KbDocument {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String docCode;

    private String title;

    private String sourceOrg;

    private String sourceUrl;

    private String publishDate;

    private String version;

    /** 1-生效 0-停用 */
    private Integer status;

    private Integer chunkCount;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
