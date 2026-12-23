package backend.service.impl;

import backend.common.UserContext;
import backend.dto.TodoItemVO;
import backend.dto.WorkbenchSummaryVO;
import backend.dto.WorkbenchTodoVO;
import backend.entity.AiConversation;
import backend.entity.AiMessage;
import backend.entity.AlertRecord;
import backend.entity.FollowupPlan;
import backend.entity.FollowupRecord;
import backend.entity.Patient;
import backend.mapper.AiConversationMapper;
import backend.mapper.AiMessageMapper;
import backend.mapper.AlertRecordMapper;
import backend.mapper.FollowupPlanMapper;
import backend.mapper.FollowupRecordMapper;
import backend.mapper.PatientMapper;
import backend.service.WorkbenchService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 顾问/医生工作台。
 *
 * <p>把三个来源的"该我处理的事"合成一条待办流：未处理预警、AI 转人工待跟进、逾期/今日随访计划。
 * 之前这三个入口分散在预警页、随访页和 AI 后台，顾问每天要来回切，容易漏掉 AI 侧的危机会话。</p>
 *
 * <p>数据隔离统一走 {@link #scopeSql}：顾问看 current_consultant_id，医生看 current_doctor_id，
 * 管理员不限制。用 {@code inSql} 子查询而不是先查患者 ID 列表，避免名下患者多时把 ID 全捞到内存。</p>
 */
@Service
public class WorkbenchServiceImpl implements WorkbenchService {

    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;

    /** 单次返回的待办上限 */
    private static final int MAX_ITEMS = 30;

    @Autowired
    private AlertRecordMapper alertRecordMapper;

    @Autowired
    private AiConversationMapper conversationMapper;

    @Autowired
    private AiMessageMapper messageMapper;

    @Autowired
    private FollowupPlanMapper planMapper;

    @Autowired
    private FollowupRecordMapper followupRecordMapper;

    @Autowired
    private PatientMapper patientMapper;

    @Override
    public WorkbenchTodoVO todo(String type) {
        Operator operator = currentOperator();
        LocalDate today = LocalDate.now();
        Map<String, Long> counts = new LinkedHashMap<>();

        // ---------- 1. 未处理预警 ----------
        Long alertCount = alertRecordMapper.selectCount(alertWrapper(operator));
        counts.put("alertUnhandled", alertCount);
        List<AlertRecord> alerts = alertCount == 0 ? new ArrayList<>()
                : alertRecordMapper.selectList(alertWrapper(operator)
                        .orderByDesc(AlertRecord::getAlertLevel)
                        .orderByDesc(AlertRecord::getCreateTime)
                        .last("LIMIT " + MAX_ITEMS));

        // ---------- 2. AI 转人工待跟进 ----------
        Long transferCount = conversationMapper.selectCount(transferWrapper(operator));
        counts.put("aiTransferPending", transferCount);
        List<AiConversation> transfers = transferCount == 0 ? new ArrayList<>()
                : conversationMapper.selectList(transferWrapper(operator)
                        .orderByDesc(AiConversation::getTransferTime)
                        .last("LIMIT " + MAX_ITEMS));

        // ---------- 3. 随访计划：逾期 + 今日 ----------
        Long overdueCount = planMapper.selectCount(planWrapper(operator).lt(FollowupPlan::getNextFollowupDate, today));
        Long todayCount = planMapper.selectCount(planWrapper(operator).eq(FollowupPlan::getNextFollowupDate, today));
        counts.put("followupOverdue", overdueCount);
        counts.put("followupToday", todayCount);

        List<FollowupPlan> plans = new ArrayList<>();
        if (overdueCount > 0 || todayCount > 0) {
            plans = planMapper.selectList(planWrapper(operator)
                    .le(FollowupPlan::getNextFollowupDate, today)
                    .orderByAsc(FollowupPlan::getNextFollowupDate)
                    .last("LIMIT " + MAX_ITEMS));
        }

        // ---------- 4. 流失风险患者（只给数量，点进去是患者列表） ----------
        counts.put("lostRisk", patientMapper.selectCount(patientWrapper(operator)
                .eq(Patient::getFollowupStatus, 4)));

        // ---------- 合并成待办流 ----------
        Set<Long> patientIds = new HashSet<>();
        alerts.forEach(a -> addIfNotNull(patientIds, a.getPatientId()));
        transfers.forEach(c -> addIfNotNull(patientIds, c.getPatientId()));
        plans.forEach(p -> addIfNotNull(patientIds, p.getPatientId()));
        Map<Long, String> patientNames = loadPatientNames(patientIds);

        Set<Long> riskConversationIds = loadRiskConversationIds(transfers);

        List<TodoItemVO> items = new ArrayList<>();
        for (AlertRecord alert : alerts) {
            TodoItemVO item = new TodoItemVO();
            item.setType("ALERT");
            item.setTypeName(alertTypeName(alert.getAlertType()));
            item.setLevel(alert.getAlertLevel() == null ? 1 : alert.getAlertLevel());
            item.setTitle(alertTypeName(alert.getAlertType()) + "：" + patientNames.getOrDefault(alert.getPatientId(), "未知患者"));
            item.setContent(alert.getAlertContent());
            item.setBizId(alert.getId());
            item.setPatientId(alert.getPatientId());
            item.setPatientName(patientNames.get(alert.getPatientId()));
            item.setBizTime(alert.getCreateTime());
            item.setAction("处理预警");
            items.add(item);
        }
        for (AiConversation conversation : transfers) {
            TodoItemVO item = new TodoItemVO();
            boolean risk = riskConversationIds.contains(conversation.getId());
            item.setType("AI_TRANSFER");
            item.setTypeName("AI 转人工");
            item.setLevel(risk ? 3 : 2);
            item.setTitle((risk ? "【危机】AI 转人工：" : "AI 转人工：")
                    + (conversation.getTitle() == null ? "未命名会话" : conversation.getTitle()));
            item.setContent(conversation.getTransferReason());
            item.setBizId(conversation.getId());
            item.setPatientId(conversation.getPatientId());
            item.setPatientName(patientNames.get(conversation.getPatientId()));
            item.setBizTime(conversation.getTransferTime());
            item.setAction("跟进会话");
            items.add(item);
        }
        for (FollowupPlan plan : plans) {
            boolean overdue = plan.getNextFollowupDate() != null && plan.getNextFollowupDate().isBefore(today);
            TodoItemVO item = new TodoItemVO();
            item.setType("FOLLOWUP");
            item.setTypeName(overdue ? "随访逾期" : "今日随访");
            item.setLevel(overdue ? 2 : 1);
            item.setTitle((overdue ? "随访已逾期：" : "今日待随访：")
                    + patientNames.getOrDefault(plan.getPatientId(), "未知患者"));
            item.setContent(overdue
                    ? "计划随访日期 " + plan.getNextFollowupDate() + "，已逾期"
                    : "计划随访日期 " + plan.getNextFollowupDate());
            item.setBizId(plan.getId());
            item.setPatientId(plan.getPatientId());
            item.setPatientName(patientNames.get(plan.getPatientId()));
            item.setBizTime(plan.getNextFollowupDate() == null ? null : plan.getNextFollowupDate().atStartOfDay());
            item.setAction("去随访");
            items.add(item);
        }

        // 紧急的排前面，同级别按时间倒序（空时间排最后）
        items.sort(Comparator
                .comparing((TodoItemVO i) -> i.getLevel() == null ? 0 : i.getLevel(), Comparator.reverseOrder())
                .thenComparing(TodoItemVO::getBizTime,
                        Comparator.nullsLast(Comparator.reverseOrder())));

        Long total = (long) items.size();
        if (type != null && !type.isBlank()) {
            String wanted = type.trim().toUpperCase();
            items.removeIf(item -> !wanted.equals(item.getType()));
        }
        if (items.size() > MAX_ITEMS) {
            items = new ArrayList<>(items.subList(0, MAX_ITEMS));
        }

        WorkbenchTodoVO vo = new WorkbenchTodoVO();
        vo.setCounts(counts);
        vo.setItems(items);
        vo.setTotal(total);
        return vo;
    }

    @Override
    public WorkbenchSummaryVO summary() {
        Operator operator = currentOperator();
        LocalDate today = LocalDate.now();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();

        WorkbenchSummaryVO vo = new WorkbenchSummaryVO();
        vo.setPatientCount(patientMapper.selectCount(patientWrapper(operator)));
        vo.setPendingFollowup(patientMapper.selectCount(patientWrapper(operator)
                .in(Patient::getFollowupStatus, 1, 2)));
        vo.setAlertUnhandled(alertRecordMapper.selectCount(alertWrapper(operator)));
        vo.setAiTransferPending(conversationMapper.selectCount(transferWrapper(operator)));

        LambdaQueryWrapper<FollowupRecord> recordWrapper = new LambdaQueryWrapper<>();
        applyFollowupRecordScope(recordWrapper, operator);
        recordWrapper.ge(FollowupRecord::getFollowupDate, monthStart);
        vo.setFollowedThisMonth(followupRecordMapper.selectCount(recordWrapper));

        LambdaQueryWrapper<AiConversation> chatWrapper = new LambdaQueryWrapper<>();
        applyConversationScope(chatWrapper, operator);
        chatWrapper.ge(AiConversation::getLastTime, today.atStartOfDay());
        vo.setAiChatToday(conversationMapper.selectCount(chatWrapper));
        return vo;
    }

    // ==========================================================
    // 查询条件
    // ==========================================================

    private LambdaQueryWrapper<AlertRecord> alertWrapper(Operator operator) {
        LambdaQueryWrapper<AlertRecord> wrapper = new LambdaQueryWrapper<AlertRecord>()
                .eq(AlertRecord::getHandleStatus, 0);
        if (operator.consultant()) {
            wrapper.eq(AlertRecord::getConsultantId, operator.userId());
        } else if (operator.doctor()) {
            wrapper.inSql(AlertRecord::getPatientId, scopeSql(operator));
        }
        return wrapper;
    }

    private LambdaQueryWrapper<AiConversation> transferWrapper(Operator operator) {
        LambdaQueryWrapper<AiConversation> wrapper = new LambdaQueryWrapper<AiConversation>()
                .eq(AiConversation::getStatus, 2)
                .eq(AiConversation::getTransferHandleStatus, 0);
        applyConversationScope(wrapper, operator);
        return wrapper;
    }

    private void applyConversationScope(LambdaQueryWrapper<AiConversation> wrapper, Operator operator) {
        if (operator.admin()) {
            return;
        }
        wrapper.inSql(AiConversation::getPatientId, scopeSql(operator));
    }

    private LambdaQueryWrapper<FollowupPlan> planWrapper(Operator operator) {
        LambdaQueryWrapper<FollowupPlan> wrapper = new LambdaQueryWrapper<FollowupPlan>()
                .in(FollowupPlan::getPlanStatus, 1, 2);
        if (operator.consultant()) {
            wrapper.eq(FollowupPlan::getConsultantId, operator.userId());
        } else if (operator.doctor()) {
            wrapper.inSql(FollowupPlan::getPatientId, scopeSql(operator));
        }
        return wrapper;
    }

    private LambdaQueryWrapper<Patient> patientWrapper(Operator operator) {
        LambdaQueryWrapper<Patient> wrapper = new LambdaQueryWrapper<>();
        if (operator.consultant()) {
            wrapper.eq(Patient::getCurrentConsultantId, operator.userId());
        } else if (operator.doctor()) {
            wrapper.eq(Patient::getCurrentDoctorId, operator.userId());
        }
        return wrapper;
    }

    private void applyFollowupRecordScope(LambdaQueryWrapper<FollowupRecord> wrapper, Operator operator) {
        if (operator.admin()) {
            return;
        }
        wrapper.inSql(FollowupRecord::getPatientId, scopeSql(operator));
    }

    /**
     * 我名下患者的 ID 子查询
     */
    private String scopeSql(Operator operator) {
        String column = operator.doctor() ? "current_doctor_id" : "current_consultant_id";
        return "SELECT id FROM patients WHERE deleted = 0 AND " + column + " = " + operator.userId();
    }

    private Set<Long> loadRiskConversationIds(List<AiConversation> transfers) {
        Set<Long> result = new HashSet<>();
        if (transfers.isEmpty()) {
            return result;
        }
        List<Long> ids = new ArrayList<>();
        transfers.forEach(c -> ids.add(c.getId()));
        List<AiMessage> risky = messageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                .in(AiMessage::getConversationId, ids)
                .eq(AiMessage::getRisk, 1)
                .select(AiMessage::getConversationId));
        risky.forEach(m -> result.add(m.getConversationId()));
        return result;
    }

    private Map<Long, String> loadPatientNames(Set<Long> patientIds) {
        Map<Long, String> names = new HashMap<>();
        if (patientIds.isEmpty()) {
            return names;
        }
        List<Patient> patients = patientMapper.selectBatchIds(patientIds);
        for (Patient patient : patients) {
            names.put(patient.getId(), patient.getRealName());
        }
        return names;
    }

    private void addIfNotNull(Set<Long> set, Long value) {
        if (value != null) {
            set.add(value);
        }
    }

    private String alertTypeName(Integer alertType) {
        if (alertType == null) {
            return "预警";
        }
        return switch (alertType) {
            case 1 -> "流失预警";
            case 2 -> "集中空档预警";
            case 3 -> "异常指标预警";
            default -> "预警";
        };
    }

    private Operator currentOperator() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new RuntimeException("未登录");
        }
        Integer role = UserContext.getRole();
        return new Operator(userId, role == null ? -1 : role);
    }

    /**
     * 当前操作人视图（避免在方法间反复取 ThreadLocal）
     */
    private record Operator(Long userId, int role) {
        boolean consultant() {
            return role == ROLE_CONSULTANT;
        }

        boolean doctor() {
            return role == ROLE_DOCTOR;
        }

        boolean admin() {
            return role == ROLE_ADMIN;
        }
    }
}
