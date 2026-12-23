package backend.dto;

import lombok.Data;

/**
 * 黑名单新增
 */
@Data
public class BlacklistSaveRequest {
    /** 1-手机号 2-身份证 3-微信openid 4-姓名 */
    private Integer targetType;
    private String targetValue;
    private String reason;
}
