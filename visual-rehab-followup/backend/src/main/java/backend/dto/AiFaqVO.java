package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 知识库 FAQ 返回结构
 */
@Data
public class AiFaqVO {

    private Long id;

    private Integer category;

    private String categoryName;

    private String question;

    private String keywords;

    private String answer;

    private Integer priority;

    private Integer hitCount;

    private Integer status;

    private LocalDateTime updateTime;
}
