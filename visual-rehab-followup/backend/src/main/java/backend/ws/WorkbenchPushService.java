package backend.ws;

import backend.entity.AlertRecord;
import backend.entity.AiConversation;
import backend.entity.Patient;
import backend.entity.User;
import backend.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 业务层推送入口：决定“这件事该让谁看见”，再交给 {@link WsSender} 发出去。
 *
 * <p>所有方法都吞掉异常。推送是锦上添花，绝不能因为它抛错把预警落库、会话转人工这些
 * 主流程回滚掉。</p>
 *
 * <p>收件人规则：</p>
 * <ul>
 *   <li>流失预警（type=1）、异常/危机预警（type=3） → 责任顾问；等级 3 时同时通知管理员</li>
 *   <li>集中空档预警（type=2） → 只通知管理员（这条本来就是审计顾问的，推给本人没意义）</li>
 *   <li>AI 转人工 → 责任顾问；危机转人工同时通知管理员</li>
 * </ul>
 */
@Slf4j
@Service
public class WorkbenchPushService {

    public static final int ALERT_LOST = 1;
    public static final int ALERT_GAP = 2;
    public static final int ALERT_ABNORMAL = 3;

    private static final int ROLE_ADMIN = 4;
    private static final long ADMIN_CACHE_MS = 60_000L;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private WsSender sender;

    @Autowired
    private WsRelay relay;

    @Autowired
    private UserMapper userMapper;

    /** 管理员 id 缓存，避免每次推送都查一遍用户表 */
    private volatile List<Long> adminCache = List.of();
    private volatile long adminCacheAt = 0L;

    // ==================== 对外推送入口 ====================

    /**
     * 新增预警
     *
     * @param patientName 可为 null（集中空档预警没有患者）
     */
    public void pushAlert(AlertRecord alert, String patientName) {
        if (alert == null) {
            return;
        }
        try {
            List<Long> targets = new ArrayList<>();
            boolean toAdminOnly = alert.getAlertType() != null && alert.getAlertType() == ALERT_GAP;
            boolean toAdmin = toAdminOnly
                    || (alert.getAlertLevel() != null && alert.getAlertLevel() >= 3);

            if (!toAdminOnly && alert.getConsultantId() != null) {
                targets.add(alert.getConsultantId());
            }
            if (toAdmin) {
                targets.addAll(adminIds());
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("alertId", alert.getId());
            data.put("alertType", alert.getAlertType());
            data.put("alertTypeName", alertTypeName(alert.getAlertType()));
            data.put("level", alert.getAlertLevel());
            data.put("title", buildAlertTitle(alert, patientName));
            data.put("content", alert.getAlertContent());
            data.put("patientId", alert.getPatientId());
            data.put("patientName", patientName);
            data.put("consultantId", alert.getConsultantId());
            data.put("bizTime", format(alert.getCreateTime()));
            data.put("refreshTodo", true);

            sendQuietly("alert", targets, data);
        } catch (Exception e) {
            log.warn("推送预警失败：alertId={}, err={}", alert.getId(), e.getMessage());
        }
    }

    /**
     * AI 会话转人工
     *
     * @param patient 会话关联的患者，可为 null（未绑定患者时只有管理员能跟进）
     * @param crisis  是否由危机识别触发
     */
    public void pushAiTransfer(AiConversation conversation, Patient patient, boolean crisis) {
        if (conversation == null) {
            return;
        }
        try {
            String patientName = patient == null ? null : patient.getRealName();
            List<Long> targets = new ArrayList<>();
            if (patient != null && patient.getCurrentConsultantId() != null) {
                targets.add(patient.getCurrentConsultantId());
            }
            if (crisis) {
                targets.addAll(adminIds());
            }
            // 没绑定患者又非危机时，只让管理员知道，否则这条会话无人跟进
            if (targets.isEmpty()) {
                targets.addAll(adminIds());
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("conversationId", conversation.getId());
            data.put("patientId", conversation.getPatientId());
            data.put("patientName", patientName);
            data.put("crisis", crisis);
            data.put("level", crisis ? 3 : 2);
            data.put("title", crisis
                    ? "【危机】AI 对话检测到自伤/自杀风险，已自动转人工"
                    : "AI 会话申请转人工");
            data.put("reason", conversation.getTransferReason());
            data.put("lastMessage", conversation.getLastMessage());
            data.put("bizTime", format(conversation.getTransferTime() != null
                    ? conversation.getTransferTime() : LocalDateTime.now()));
            data.put("refreshTodo", true);

            sendQuietly("ai_transfer", targets, data);
        } catch (Exception e) {
            log.warn("推送 AI 转人工失败：conversationId={}, err={}", conversation.getId(), e.getMessage());
        }
    }

    /**
     * 只推“刷一下待办”的轻量事件（比如随访计划变动），不带业务详情
     */
    public void pushTodoRefresh(List<Long> userIds, String reason) {
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("reason", reason);
            data.put("refreshTodo", true);
            sendQuietly("todo_refresh", userIds, data);
        } catch (Exception e) {
            log.warn("推送待办刷新失败：{}", e.getMessage());
        }
    }

    // ==================== 内部方法 ====================

    private void sendQuietly(String event, List<Long> userIds, Map<String, Object> data) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        int delivered = sender.sendToUsers(userIds, WsEvent.of(event, data));
        log.info("WebSocket 推送 {}：目标 {} 人，投递 {}（relay={}）",
                event, userIds.size(), delivered, relay.isEnabled());
    }

    private List<Long> adminIds() {
        long now = System.currentTimeMillis();
        if (now - adminCacheAt < ADMIN_CACHE_MS && !adminCache.isEmpty()) {
            return adminCache;
        }
        List<Long> ids = userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getId)
                        .eq(User::getRole, ROLE_ADMIN)
                        .eq(User::getAccountStatus, 1))
                .stream().map(User::getId).toList();
        adminCache = ids;
        adminCacheAt = now;
        return ids;
    }

    private String buildAlertTitle(AlertRecord alert, String patientName) {
        String who = patientName == null ? "患者" : patientName;
        Integer type = alert.getAlertType();
        if (type == null) {
            return "新预警";
        }
        return switch (type) {
            case ALERT_LOST -> "患者流失风险：" + who;
            case ALERT_GAP -> "顾问集中建档预警";
            case ALERT_ABNORMAL -> (alert.getAlertLevel() != null && alert.getAlertLevel() >= 3 ? "【危机】" : "")
                    + "异常指标预警：" + who;
            default -> "新预警：" + who;
        };
    }

    private String alertTypeName(Integer type) {
        if (type == null) {
            return "预警";
        }
        return switch (type) {
            case ALERT_LOST -> "流失预警";
            case ALERT_GAP -> "集中空档预警";
            case ALERT_ABNORMAL -> "异常指标预警";
            default -> "预警";
        };
    }

    private String format(LocalDateTime time) {
        return time == null ? null : TIME_FMT.format(time);
    }
}
