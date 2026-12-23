package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("operation_logs")
public class OperationLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Integer roleType; // 1-患者，2-顾问，3-医生，4-管理员
    private String module;
    private String operationType; // 如 view_full_phone, export, change_owner
    private Long targetId;
    private String requestMethod;
    private String requestUrl;
    private String ipAddress;
    private String userAgent; // 设备指纹
    private String beforeData; // 变更前JSON
    private String afterData; // 变更后JSON
    private String operationDescription;
    private Integer status; // 1-成功，0-失败
    private LocalDateTime createTime;
}