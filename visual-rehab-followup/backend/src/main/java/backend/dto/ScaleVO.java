package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 量表定义返回
 */
@Data
public class ScaleVO {
    private Long id;
    private String scaleName;
    private String scaleCode;
    private Integer scaleType;
    private String questionJson;
    private String scoreRule;
    private Integer status;
    private LocalDateTime createTime;
}
