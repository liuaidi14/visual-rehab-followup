package backend.service.impl;

import backend.common.UserContext;
import backend.dto.AlertRuleUpdateRequest;
import backend.entity.AlertRule;
import backend.mapper.AlertRuleMapper;
import backend.service.AlertRuleService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 规则参数读取带 60s 本地缓存；后台修改后立即失效，避免每次扫描都打库。
 */
@Service
public class AlertRuleServiceImpl implements AlertRuleService {

    @Autowired
    private AlertRuleMapper ruleMapper;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private volatile Map<String, AlertRule> cache;
    private volatile long cacheAt = 0L;
    private static final long TTL_MS = 60_000L;

    private Map<String, AlertRule> cached() {
        Map<String, AlertRule> local = cache;
        if (local != null && System.currentTimeMillis() - cacheAt < TTL_MS) {
            return local;
        }
        synchronized (this) {
            if (cache == null || System.currentTimeMillis() - cacheAt >= TTL_MS) {
                List<AlertRule> all = ruleMapper.selectList(new LambdaQueryWrapper<AlertRule>().orderByAsc(AlertRule::getId));
                cache = all.stream().collect(Collectors.toMap(AlertRule::getRuleCode, r -> r, (a, b) -> a, LinkedHashMap::new));
                cacheAt = System.currentTimeMillis();
            }
            return cache;
        }
    }

    @Override
    public List<AlertRule> list() {
        invalidate();
        return ruleMapper.selectList(new LambdaQueryWrapper<AlertRule>().orderByAsc(AlertRule::getId));
    }

    @Override
    public Map<String, Object> params(String ruleCode) {
        if (!StringUtils.hasText(ruleCode)) {
            return null;
        }
        AlertRule rule = cached().get(ruleCode);
        if (rule == null || rule.getEnabled() == null || rule.getEnabled() != 1) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(rule.getParamsJson());
            if (node == null || !node.isObject()) {
                return null;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> map = objectMapper.convertValue(node, Map.class);
            return map;
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    @Override
    public Map<String, String> ruleNames() {
        return cached().values().stream().collect(Collectors.toMap(AlertRule::getRuleCode, AlertRule::getRuleName, (a, b) -> a));
    }

    @Override
    public void update(Long id, AlertRuleUpdateRequest request) {
        if (id == null) {
            throw new RuntimeException("规则 ID 不能为空");
        }
        AlertRule rule = ruleMapper.selectById(id);
        if (rule == null) {
            throw new RuntimeException("规则不存在");
        }
        if (request == null) {
            throw new RuntimeException("请求体不能为空");
        }
        AlertRule upd = new AlertRule();
        upd.setId(id);
        if (request.getParamsJson() != null) {
            String json = request.getParamsJson().trim();
            try {
                JsonNode n = objectMapper.readTree(json);
                if (n == null || !n.isObject()) {
                    throw new RuntimeException("paramsJson 必须是 JSON 对象");
                }
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException("paramsJson 不是合法 JSON：" + e.getMessage());
            }
            upd.setParamsJson(json);
        }
        if (request.getBasisText() != null) {
            if (!StringUtils.hasText(request.getBasisText())) {
                throw new RuntimeException("依据说明不能为空（需写明业务口径 / 文献 / 待访谈校准）");
            }
            upd.setBasisText(request.getBasisText().trim());
        }
        if (request.getBasisSource() != null) {
            upd.setBasisSource(request.getBasisSource().trim());
        }
        if (request.getAlertLevel() != null) {
            if (request.getAlertLevel() < 1 || request.getAlertLevel() > 3) {
                throw new RuntimeException("预警等级只能是 1-3");
            }
            upd.setAlertLevel(request.getAlertLevel());
        }
        if (request.getEnabled() != null) {
            upd.setEnabled(request.getEnabled() == 0 ? 0 : 1);
        }
        upd.setUpdateUserId(UserContext.getUserId());
        upd.setUpdateTime(LocalDateTime.now());
        ruleMapper.updateById(upd);
        invalidate();
    }

    @Override
    public void invalidate() {
        cache = null;
        cacheAt = 0L;
    }
}
