package backend.dto;

import lombok.Data;

/**
 * 用户信息返回（手机号脱敏）
 */
@Data
public class UserInfoResponse {
    private Long userId;
    private String username;
    private String realName;
    private String phone;
    private String avatarUrl;
    private Integer gender;
    private Integer role;
    private String regionCode;
    private Long hospitalId;
    private Long departmentId;
    private Long teamId;
    private String employeeNo;
    private Integer accountStatus;
}
