package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 黑名单返回
 */
@Data
public class BlacklistVO {
    private Long id;
    private Integer targetType;
    private String targetValue;
    private String reason;
    private Long operatorId;
    private String operatorName;
    private Integer status;
    private LocalDateTime createTime;
}
