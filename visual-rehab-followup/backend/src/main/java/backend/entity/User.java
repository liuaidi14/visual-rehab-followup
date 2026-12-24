package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("users")
public class User {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String password;
    private String phone;
    private String wechatOpenid;
    private String realName;
    private Integer gender;
    private String avatarUrl;
    private Integer role; // 1-患者，2-随访顾问，3-医生，4-管理员，5-区域经理
    private Long hospitalId;
    /** 管辖区域编码（GB/T 2260 前缀，2 位=省 / 4 位=市 / 6 位=区县），区域经理必填 */
    private String regionCode;
    private Long departmentId;
    private Long teamId;
    private String employeeNo;
    private Integer accountStatus; // 0-禁用，1-正常，2-离职/流失
    private LocalDateTime lastLoginTime;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}