package backend.dto;

import lombok.Data;

/**
 * 管理端用户查询条件
 */
@Data
public class AdminUserQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    /** 用户名/姓名/手机号/工号 模糊搜索 */
    private String keyword;
    private Integer role;
    private Long hospitalId;
    private Long departmentId;
    /** 0-禁用 1-正常 2-离职 */
    private Integer accountStatus;
}
