package backend.dto;

import lombok.Data;

/**
 * 管理端新增/编辑用户
 */
@Data
public class AdminUserSaveRequest {
    private String username;
    /** 新增时必填；编辑时留空表示不修改密码 */
    private String password;
    private String realName;
    private String phone;
    private Integer gender;
    private String avatarUrl;
    /** 1-患者 2-随访顾问 3-医生 4-管理员 5-区域经理 */
    private Integer role;
    /** 管辖区域编码：2 位=省 / 4 位=市 / 6 位=区县，区域经理必填 */
    private String regionCode;
    private Long hospitalId;
    private Long departmentId;
    private Long teamId;
    private String employeeNo;
    private String remark;
}
