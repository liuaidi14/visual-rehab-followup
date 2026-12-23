package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志返回（用于管理端审计页）
 */
@Data
public class OperationLogVO {
    private Long id;
    private Long userId;
    private String userName;
    private String employeeNo;
    private Integer roleType;
    private String roleName;
    private String module;
    private String operationType;
    private Long targetId;
    private String requestMethod;
    private String requestUrl;
    private String ipAddress;
    private String userAgent;
    private String operationDescription;
    private Integer status;
    private LocalDateTime createTime;
}
