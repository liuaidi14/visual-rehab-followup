package backend.dto;

import lombok.Data;

/**
 * 预警规则更新请求（管理员）
 */
@Data
public class AlertRuleUpdateRequest {

    /** 阈值/权重 JSON；必须为合法 JSON 对象 */
    private String paramsJson;

    /** 依据说明（不能为空，要求写明是业务口径/文献/待访谈校准） */
    private String basisText;

    private String basisSource;

    private Integer alertLevel;

    private Integer enabled;
}
