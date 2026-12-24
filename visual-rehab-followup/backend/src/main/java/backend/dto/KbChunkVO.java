package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 知识块管理端展示
 */
@Data
public class KbChunkVO {

    private Long id;
    private Long docId;
    private String docCode;
    private String docTitle;
    private Integer chunkNo;
    private String chunkType;
    private String qaCode;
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
    private String diseaseTags;
    private String sourceTitle;
    private Integer enabled;
    private Integer vectorStatus;
    private LocalDateTime updateTime;
}
