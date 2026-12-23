package backend.dto;

import lombok.Data;

/**
 * 登录返回结果
 */
@Data
public class LoginResponse {
    private String token;
    private Long userId;
    private String username;
    private String realName;
    private String phone;
    private Integer role;
    private String regionCode;
    private Long hospitalId;
    private Long departmentId;
}
