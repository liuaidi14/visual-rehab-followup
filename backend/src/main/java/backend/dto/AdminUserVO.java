package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端用户返回
 */
@Data
public class AdminUserVO {
    private Long id;
    private String username;
    private String realName;
    /** 脱敏手机号 */
    private String phone;
    private Integer gender;
    private String avatarUrl;
    private Integer role;
    /** 管辖区域编码（区域经理） */
    private String regionCode;
    private Long hospitalId;
    private String hospitalName;
    private Long departmentId;
    private Long teamId;
    private String employeeNo;
    private Integer accountStatus;
    private LocalDateTime lastLoginTime;
    private String remark;
    private LocalDateTime createTime;
}
