package backend.dto;

import lombok.Data;

/**
 * 离职处理请求
 */
@Data
public class ResignRequest {
    /** 患者转移给谁；为空表示收归公司（置空责任人） */
    private Long transferToUserId;
    private String reason;
}
