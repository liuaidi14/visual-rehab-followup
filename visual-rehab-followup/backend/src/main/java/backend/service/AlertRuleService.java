package backend.service;

import backend.dto.AlertRuleUpdateRequest;
import backend.entity.AlertRule;

import java.util.List;
import java.util.Map;

/**
 * 预警规则与阈值配置
 */
public interface AlertRuleService {

    List<AlertRule> list();

    /** 取规则参数（已解析 JSON）；规则不存在或被停用时返回 null（调用方用默认常量） */
    Map<String, Object> params(String ruleCode);

    /** 批量取规则名映射 */
    Map<String, String> ruleNames();

    void update(Long id, AlertRuleUpdateRequest request);

    /** 清缓存（测试或后台修改后立即生效） */
    void invalidate();
}
