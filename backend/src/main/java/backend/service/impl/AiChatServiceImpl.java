package backend.service.impl;

import backend.common.BizException;
import backend.ai.AiStreamHandler;
import backend.ai.BailianClient;
import backend.ai.CrisisGuard;
import backend.ai.LlmException;
import backend.ai.LlmMessage;
import backend.ai.LlmResult;
import backend.ai.LocalAnswerEngine;
import backend.ai.SystemPrompt;
import backend.ai.TopicClassifier;
import backend.common.UserContext;
import backend.config.AiProperties;
import backend.dto.AiChatRequest;
import backend.dto.AiChatResponse;
import backend.dto.AiConversationQueryRequest;
import backend.dto.AiConversationVO;
import backend.dto.AiMessageVO;
import backend.dto.PageResult;
import backend.entity.AiConversation;
import backend.entity.AiFaq;
import backend.entity.AiMessage;
import backend.entity.AlertRecord;
import backend.entity.Patient;
import backend.mapper.AiConversationMapper;
import backend.mapper.AiFaqMapper;
import backend.mapper.AiMessageMapper;
import backend.mapper.AlertRecordMapper;
import backend.mapper.PatientMapper;
import backend.service.AiChatService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * AI 康复助手实现。
 *
 * <p>核心流程：风险识别 → 话题分类 → 上下文组装 → 大模型调用（失败降级本地知识库）→ 落库。</p>
 *
 * <p>注意：{@link #chat} 故意不加 {@code @Transactional}。大模型调用耗时可达数十秒，
 * 若包在事务里会长时间占用数据库连接；而聊天记录本身是"发了就该留下"的日志，
 * 用户消息先落库、回复后落库，反而比整体回滚更符合业务预期。</p>
 */
@Service
public class AiChatServiceImpl implements AiChatService {

    private static final Logger log = LoggerFactory.getLogger(AiChatServiceImpl.class);

    private static final int ROLE_PATIENT = 1;
    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;

    private static final int STATUS_ACTIVE = 1;
    private static final int STATUS_TRANSFERRED = 2;
    private static final int STATUS_CLOSED = 3;

    private static final int MAX_CONTENT_LENGTH = 1000;
    private static final int TITLE_LENGTH = 24;
    private static final int PREVIEW_LENGTH = 200;

    @Autowired
    private AiConversationMapper conversationMapper;

    @Autowired
    private AiMessageMapper messageMapper;

    @Autowired
    private AiFaqMapper faqMapper;

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private AlertRecordMapper alertRecordMapper;

    @Autowired
    private AiProperties aiProperties;

    @Autowired
    private BailianClient bailianClient;

    @Autowired
    private CrisisGuard crisisGuard;

    @Autowired
    private TopicClassifier topicClassifier;

    @Autowired
    private LocalAnswerEngine localAnswerEngine;

    @Autowired
    private SystemPrompt systemPrompt;

    @Autowired
    private backend.ws.WorkbenchPushService workbenchPushService;

    // ==========================================================
    // 对话
    // ==========================================================

    @Override
    public AiChatResponse chat(AiChatRequest request) {
        Prepared prepared = prepare(request);

        long start = System.currentTimeMillis();
        Answer answer = answer(prepared, null);
        int costMs = (int) (System.currentTimeMillis() - start);

        PersistResult persisted = persist(prepared, answer, costMs);

        AiChatResponse response = new AiChatResponse();
        response.setConversationId(prepared.conversation().getId());
        response.setUserMessageId(prepared.userMessage().getId());
        response.setReplyMessageId(persisted.message().getId());
        response.setReply(answer.reply());
        response.setTopic(prepared.topic());
        response.setTopicName(topicClassifier.topicName(prepared.topic()));
        response.setSource(answer.source());
        response.setMode(aiProperties.effectiveMode());
        response.setRisk(prepared.risk().hit());
        response.setSuggestTransfer(prepared.risk().hit());
        response.setReferences(answer.references());
        response.setCostMs(costMs);
        response.setMessageCount(persisted.messageCount());
        return response;
    }

    @Override
    public void chatStream(AiChatRequest request, AiStreamHandler handler) {
        Prepared prepared;
        try {
            prepared = prepare(request);
        } catch (RuntimeException e) {
            handler.onError(e.getMessage());
            return;
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("conversationId", prepared.conversation().getId());
        meta.put("userMessageId", prepared.userMessage().getId());
        meta.put("topic", prepared.topic());
        meta.put("topicName", topicClassifier.topicName(prepared.topic()));
        meta.put("mode", aiProperties.effectiveMode());
        meta.put("risk", prepared.risk().hit());
        handler.onMeta(meta);

        long start = System.currentTimeMillis();
        Answer answer;
        try {
            answer = answer(prepared, handler::onDelta);
        } catch (RuntimeException e) {
            log.error("流式回答失败", e);
            handler.onError("生成回复失败：" + e.getMessage());
            return;
        }
        int costMs = (int) (System.currentTimeMillis() - start);

        PersistResult persisted = persist(prepared, answer, costMs);

        Map<String, Object> done = new LinkedHashMap<>();
        done.put("replyMessageId", persisted.message().getId());
        done.put("source", answer.source());
        done.put("references", answer.references());
        done.put("suggestTransfer", prepared.risk().hit());
        done.put("messageCount", persisted.messageCount());
        done.put("costMs", costMs);
        handler.onDone(done);
    }

    // ==========================================================
    // 对话内部流程
    // ==========================================================

    /**
     * 一轮对话的上下文快照
     */
    private record Prepared(Long userId, AiConversation conversation, Patient patient,
                            boolean hasConsultant, Integer topic,
                            CrisisGuard.Result risk, AiMessage userMessage) {
    }

    /**
     * 生成结果
     */
    private record Answer(String reply, String source, Long refFaqId,
                          List<String> references, int promptTokens, int completionTokens) {
    }

    /**
     * 落库结果
     */
    private record PersistResult(AiMessage message, int messageCount) {
    }

    /**
     * 校验入参、定位会话、风险识别、话题分类，并先把用户消息落库
     */
    private Prepared prepare(AiChatRequest request) {
        Long userId = requireLogin();
        String content = normalizeContent(request.getContent());

        AiConversation conversation = resolveConversation(request, userId, content);
        Patient patient = loadPatient(conversation.getPatientId());
        boolean hasConsultant = patient != null && patient.getCurrentConsultantId() != null;

        // 风险识别优先于一切正常回答
        CrisisGuard.Result risk = crisisGuard.scan(content);

        // 话题分类：本次判不出来就沿用会话已有话题
        Integer topic = topicClassifier.classify(content);
        if (topic == null) {
            topic = conversation.getTopic();
        }

        // 用户消息先落库：即使后续大模型失败，也要留下用户说过的内容
        AiMessage userMessage = saveMessage(conversation.getId(), "user", content, "text",
                topic, null, null, risk.hit() ? 1 : 0, null, null, 0);

        return new Prepared(userId, conversation, patient, hasConsultant, topic, risk, userMessage);
    }

    /**
     * 生成回答。sink 为空表示同步模式；不为空则边生成边回调。
     */
    private Answer answer(Prepared prepared, Consumer<String> sink) {
        String content = prepared.userMessage().getContent();

        if (prepared.risk().hit()) {
            // 风险拦截：固定话术，不交给大模型自由生成
            String reply = crisisGuard.crisisReply(prepared.risk(), prepared.hasConsultant());
            log.warn("AI 对话命中风险关键词：userId={}, patientId={}, kind={}, keyword={}",
                    prepared.userId(), prepared.conversation().getPatientId(),
                    prepared.risk().kind(), prepared.risk().keyword());
            emit(sink, reply);
            return new Answer(reply, "rule", null, new ArrayList<>(), 0, 0);
        }

        List<AiFaq> refs = localAnswerEngine.recallForPrompt(content, prepared.topic(), aiProperties.getFaqTop());
        List<String> titles = new ArrayList<>();
        for (AiFaq faq : refs) {
            titles.add(faq.getQuestion());
        }

        if (bailianClient.available()) {
            try {
                List<LlmMessage> messages = buildMessages(prepared.conversation(), content, prepared.topic(),
                        refs, prepared.hasConsultant(), prepared.patient(), prepared.userMessage().getId());
                if (sink == null) {
                    LlmResult result = bailianClient.chat(messages);
                    return new Answer(result.content(), "bailian", null, titles,
                            result.promptTokens(), result.completionTokens());
                }
                StringBuilder buffer = new StringBuilder();
                LlmResult result = bailianClient.chatStream(messages, piece -> {
                    buffer.append(piece);
                    sink.accept(piece);
                });
                return new Answer(result.content(), "bailian", null, titles,
                        result.promptTokens(), result.completionTokens());
            } catch (LlmException e) {
                log.warn("百炼调用失败，降级本地知识库：{}", e.getMessage());
            }
        }

        LocalAnswerEngine.Match match = localAnswerEngine.matchOne(content, prepared.topic());
        String reply = localAnswerEngine.answer(content, prepared.topic(), match);
        String source = match.hit() ? "local" : "rule";
        Long refFaqId = null;
        if (match.hit()) {
            refFaqId = match.faq().getId();
            if (titles.isEmpty()) {
                titles.add(match.faq().getQuestion());
            }
        }
        streamLocally(sink, reply);
        return new Answer(reply, source, refFaqId, titles, 0, 0);
    }

    /**
     * 回复落库并同步会话状态；命中风险时自动转人工并生成紧急预警
     */
    private PersistResult persist(Prepared prepared, Answer answer, int costMs) {
        AiConversation conversation = prepared.conversation();
        boolean risk = prepared.risk().hit();

        AiMessage replyMessage = saveMessage(conversation.getId(), "assistant", answer.reply(),
                risk ? "remind" : "text", prepared.topic(), answer.source(), answer.refFaqId(),
                risk ? 1 : 0, answer.promptTokens(), answer.completionTokens(), costMs);

        int newStatus = conversation.getStatus() == null ? STATUS_ACTIVE : conversation.getStatus();
        if (risk) {
            newStatus = STATUS_TRANSFERRED;
            AlertRecord alert = createRiskAlert(conversation.getPatientId(), prepared.risk());
            if (alert != null) {
                workbenchPushService.pushAlert(alert,
                        prepared.patient() == null ? null : prepared.patient().getRealName());
            }
        }
        int messageCount = (conversation.getMessageCount() == null ? 0 : conversation.getMessageCount()) + 2;
        String transferReason = !risk ? null
                : prepared.risk().kind() == CrisisGuard.Kind.EYE_EMERGENCY
                        ? "AI 检测到眼部急症信号，自动转人工"
                        : "AI 检测到自伤/自杀风险，自动转人工";
        updateConversation(conversation.getId(), prepared.topic(), newStatus, answer.reply(), messageCount,
                transferReason);

        // 危机转人工要立刻推到顾问工作台，不能等对方手动刷新
        if (risk) {
            conversation.setStatus(STATUS_TRANSFERRED);
            conversation.setTransferReason(transferReason);
            conversation.setTransferTime(LocalDateTime.now());
            conversation.setLastMessage(answer.reply());
            workbenchPushService.pushAiTransfer(conversation, prepared.patient(), true);
        }

        return new PersistResult(replyMessage, messageCount);
    }

    private void emit(Consumer<String> sink, String text) {
        if (sink != null && text != null && !text.isEmpty()) {
            sink.accept(text);
        }
    }

    /**
     * 本地模式下没有真实流，按片段模拟打字效果，让前端交互保持一致
     */
    private void streamLocally(Consumer<String> sink, String reply) {
        if (sink == null || reply == null || reply.isEmpty()) {
            return;
        }
        int chunk = 18;
        for (int i = 0; i < reply.length(); i += chunk) {
            sink.accept(reply.substring(i, Math.min(i + chunk, reply.length())));
            try {
                Thread.sleep(15);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }


    /**
     * 组装送给大模型的完整上下文：system + 最近若干轮历史 + 本轮问题
     *
     * @param beforeMessageId 本轮用户消息的 ID，历史只取它之前的，避免重复带上本轮问题
     */
    private List<LlmMessage> buildMessages(AiConversation conversation, String content, Integer topic,
                                           List<AiFaq> references, boolean hasConsultant, Patient patient,
                                           Long beforeMessageId) {
        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(
                systemPrompt.build(topic, references, hasConsultant, patientBrief(patient))));

        int turns = Math.max(1, aiProperties.getHistoryTurns());
        List<AiMessage> history = messageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversation.getId())
                .in(AiMessage::getRole, "user", "assistant")
                .eq(AiMessage::getRisk, 0)
                .lt(AiMessage::getId, beforeMessageId)
                .orderByDesc(AiMessage::getId)
                .last("LIMIT " + (turns * 2)));

        // 风险消息不进历史，避免把危机表达当普通上下文再"分析"一遍
        Collections.reverse(history);
        for (AiMessage item : history) {
            String role = "assistant".equals(item.getRole()) ? "assistant" : "user";
            if (item.getContent() == null || item.getContent().isBlank()) {
                continue;
            }
            messages.add(new LlmMessage(role, item.getContent()));
        }
        messages.add(LlmMessage.user(content));
        return messages;
    }

    // ==========================================================
    // 会话管理
    // ==========================================================

    @Override
    public PageResult<AiConversationVO> pageConversations(AiConversationQueryRequest request) {
        Long userId = requireLogin();
        Integer role = UserContext.getRole();
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<AiConversation> wrapper = new LambdaQueryWrapper<>();
        // 数据隔离：管理员可看全部并可按用户筛选；其他人只能看自己的会话
        if (role == null || role != ROLE_ADMIN) {
            wrapper.eq(AiConversation::getUserId, userId);
        } else if (request.getUserId() != null) {
            wrapper.eq(AiConversation::getUserId, request.getUserId());
        }
        if (request.getTopic() != null) {
            wrapper.eq(AiConversation::getTopic, request.getTopic());
        }
        if (request.getStatus() != null) {
            wrapper.eq(AiConversation::getStatus, request.getStatus());
        }
        if (request.getKeyword() != null && !request.getKeyword().isBlank()) {
            String kw = request.getKeyword().trim();
            wrapper.and(w -> w.like(AiConversation::getTitle, kw).or().like(AiConversation::getLastMessage, kw));
        }
        wrapper.orderByDesc(AiConversation::getLastTime).orderByDesc(AiConversation::getId);

        PageHelper.startPage(pageNum, pageSize);
        List<AiConversation> list = conversationMapper.selectList(wrapper);
        PageInfo<AiConversation> pageInfo = new PageInfo<>(list);
        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toConversationVOList(list));
    }

    @Override
    public AiConversationVO getConversation(Long id) {
        AiConversation conversation = getConversationOrThrow(id);
        List<AiConversationVO> voList = toConversationVOList(Collections.singletonList(conversation));
        return voList.get(0);
    }

    @Override
    public List<AiMessageVO> listMessages(Long conversationId) {
        AiConversation conversation = getConversationOrThrow(conversationId);
        List<AiMessage> messages = messageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversation.getId())
                .orderByAsc(AiMessage::getId));
        List<AiMessageVO> voList = new ArrayList<>(messages.size());
        for (AiMessage message : messages) {
            AiMessageVO vo = new AiMessageVO();
            vo.setId(message.getId());
            vo.setConversationId(message.getConversationId());
            vo.setRole(message.getRole());
            vo.setContent(message.getContent());
            vo.setContentType(message.getContentType());
            vo.setTopic(message.getTopic());
            vo.setSource(message.getSource());
            vo.setRisk(message.getRisk() != null && message.getRisk() == 1);
            vo.setCreateTime(message.getCreateTime());
            voList.add(vo);
        }
        return voList;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteConversation(Long conversationId) {
        AiConversation conversation = getConversationOrThrow(conversationId);
        Integer role = UserContext.getRole();
        // 只有会话本人或管理员能删除
        if (role == null || role != ROLE_ADMIN) {
            if (conversation.getUserId() == null || !conversation.getUserId().equals(UserContext.getUserId())) {
                throw BizException.forbidden("无权删除该会话");
            }
        }
        conversationMapper.deleteById(conversationId);
        messageMapper.delete(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversationId));
    }

    @Override
    public void transferToHuman(Long conversationId, String reason) {
        AiConversation conversation = getConversationOrThrow(conversationId);
        if (conversation.getStatus() != null && conversation.getStatus() == STATUS_CLOSED) {
            throw new RuntimeException("会话已结束，无法转人工");
        }
        if (conversation.getStatus() != null && conversation.getStatus() == STATUS_TRANSFERRED) {
            return;
        }
        String finalReason = (reason == null || reason.isBlank()) ? "用户主动申请转人工" : reason.trim();

        AiConversation update = new AiConversation();
        update.setId(conversationId);
        update.setStatus(STATUS_TRANSFERRED);
        update.setTransferReason(truncate(finalReason, 255));
        update.setTransferTime(LocalDateTime.now());
        conversationMapper.updateById(update);

        // 留一条系统提示，用户回到会话能看到"已转人工"
        saveMessage(conversationId, "assistant",
                "已将本次对话转给人工随访顾问，顾问看到后会尽快联系你。在等待期间你仍然可以继续在这里留言。",
                "text", conversation.getTopic(), "rule", null, 0, null, null, 0);

        // 实时推给责任顾问的工作台
        conversation.setStatus(STATUS_TRANSFERRED);
        conversation.setTransferReason(truncate(finalReason, 255));
        conversation.setTransferTime(update.getTransferTime());
        workbenchPushService.pushAiTransfer(conversation, loadPatient(conversation.getPatientId()), false);
    }

    @Override
    public void handleTransfer(Long conversationId) {
        AiConversation conversation = getConversationOrThrow(conversationId);
        if (conversation.getStatus() == null || conversation.getStatus() != STATUS_TRANSFERRED) {
            throw new RuntimeException("该会话尚未转人工，无需跟进");
        }
        Integer role = UserContext.getRole();
        boolean isOwner = conversation.getUserId() != null
                && conversation.getUserId().equals(UserContext.getUserId());
        // 患者本人不能替顾问把待办划掉
        if (isOwner && (role == null || role == ROLE_PATIENT)) {
            throw new RuntimeException("只有顾问、医生或管理员可以标记跟进完成");
        }
        if (conversation.getTransferHandleStatus() != null && conversation.getTransferHandleStatus() == 1) {
            return;
        }
        AiConversation update = new AiConversation();
        update.setId(conversationId);
        update.setTransferHandleStatus(1);
        update.setTransferHandleUserId(UserContext.getUserId());
        update.setTransferHandleTime(LocalDateTime.now());
        conversationMapper.updateById(update);
    }

    @Override
    public void closeConversation(Long conversationId) {
        AiConversation conversation = getConversationOrThrow(conversationId);
        AiConversation update = new AiConversation();
        update.setId(conversation.getId());
        update.setStatus(STATUS_CLOSED);
        conversationMapper.updateById(update);
    }

    @Override
    public Map<String, Object> status() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("enabled", aiProperties.isEnabled());
        map.put("mode", aiProperties.effectiveMode());
        map.put("model", aiProperties.isConfigured() ? aiProperties.getModel() : null);
        map.put("faqCount", faqMapper.selectCount(new LambdaQueryWrapper<AiFaq>().eq(AiFaq::getStatus, 1)));
        map.put("modeText", aiProperties.isConfigured()
                ? "已接入阿里百炼（" + aiProperties.getModel() + "）"
                : "当前为本地知识库模式，配置 DASHSCOPE_API_KEY 后可使用大模型对话");
        return map;
    }

    // ==========================================================
    // 内部方法
    // ==========================================================

    private Long requireLogin() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new RuntimeException("未登录");
        }
        return userId;
    }

    private String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            throw new RuntimeException("请输入内容");
        }
        String trimmed = content.trim();
        if (trimmed.length() > MAX_CONTENT_LENGTH) {
            throw new RuntimeException("单条消息不能超过 " + MAX_CONTENT_LENGTH + " 字");
        }
        return trimmed;
    }

    /**
     * 取已有会话或新建会话
     */
    private AiConversation resolveConversation(AiChatRequest request, Long userId, String content) {
        if (request.getConversationId() != null) {
            AiConversation conversation = getConversationOrThrow(request.getConversationId());
            if (conversation.getStatus() != null && conversation.getStatus() == STATUS_CLOSED) {
                throw new RuntimeException("会话已结束，请新建会话");
            }
            return conversation;
        }
        AiConversation conversation = new AiConversation();
        conversation.setUserId(userId);
        conversation.setPatientId(resolvePatientId(userId, request.getPatientId()));
        conversation.setStatus(STATUS_ACTIVE);
        conversation.setMessageCount(0);
        conversation.setTitle(truncate(content, TITLE_LENGTH));
        conversation.setLastMessage(truncate(content, PREVIEW_LENGTH));
        conversation.setLastTime(LocalDateTime.now());
        conversation.setTopic(topicClassifier.classify(content));
        conversationMapper.insert(conversation);
        return conversation;
    }

    /**
     * 会话关联的患者：显式传入优先；患者本人登录时自动关联自己的档案
     */
    private Long resolvePatientId(Long userId, Long requestPatientId) {
        if (requestPatientId != null) {
            Patient patient = patientMapper.selectById(requestPatientId);
            if (patient == null) {
                throw new RuntimeException("患者不存在");
            }
            return patient.getId();
        }
        Integer role = UserContext.getRole();
        if (role != null && role == ROLE_PATIENT) {
            List<Patient> mine = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                    .eq(Patient::getUserId, userId)
                    .last("LIMIT 1"));
            if (!mine.isEmpty()) {
                return mine.get(0).getId();
            }
        }
        return null;
    }

    private Patient loadPatient(Long patientId) {
        return patientId == null ? null : patientMapper.selectById(patientId);
    }

    /**
     * 拼给模型的用户背景。刻意不含姓名、手机号等直接标识，避免隐私进入第三方模型。
     */
    private String patientBrief(Patient patient) {
        if (patient == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        if (patient.getPrimaryDisease() != null && !patient.getPrimaryDisease().isBlank()) {
            sb.append("主要诊断：").append(patient.getPrimaryDisease()).append("；");
        }
        if (patient.getFollowupStatus() != null) {
            sb.append("随访状态：").append(followupStatusName(patient.getFollowupStatus())).append("；");
        }
        if (patient.getFollowupCompliance() != null) {
            sb.append("训练依从性：").append(patient.getFollowupCompliance()).append("/5；");
        }
        if (patient.getNextFollowupDate() != null) {
            sb.append("下次随访日期：").append(patient.getNextFollowupDate()).append("；");
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private String followupStatusName(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 1 -> "待随访";
            case 2 -> "随访中";
            case 3 -> "已随访";
            case 4 -> "流失预警";
            case 5 -> "已流失";
            default -> "未知";
        };
    }

    private AiMessage saveMessage(Long conversationId, String role, String content, String contentType,
                                  Integer topic, String source, Long refFaqId, Integer risk,
                                  Integer promptTokens, Integer completionTokens, Integer costMs) {
        AiMessage message = new AiMessage();
        message.setConversationId(conversationId);
        message.setRole(role);
        message.setContent(content);
        message.setContentType(contentType);
        message.setTopic(topic);
        message.setSource(source);
        message.setRefFaqId(refFaqId);
        message.setRisk(risk == null ? 0 : risk);
        message.setPromptTokens(promptTokens);
        message.setCompletionTokens(completionTokens);
        message.setCostMs(costMs);
        message.setCreateTime(LocalDateTime.now());
        messageMapper.insert(message);
        return message;
    }

    private void updateConversation(Long id, Integer topic, Integer status, String lastMessage,
                                    Integer messageCount, String transferReason) {
        AiConversation update = new AiConversation();
        update.setId(id);
        update.setTopic(topic);
        update.setStatus(status);
        update.setLastMessage(truncate(lastMessage, PREVIEW_LENGTH));
        update.setLastTime(LocalDateTime.now());
        update.setMessageCount(messageCount);
        if (transferReason != null) {
            update.setTransferReason(transferReason);
            update.setTransferTime(LocalDateTime.now());
        }
        conversationMapper.updateById(update);
    }

    /**
     * 风险会话生成紧急预警，2 小时内同一患者不重复生成，避免刷屏
     */
    /**
     * 危机预警落库。同一患者 2 小时内已有未处理的同类预警时不再重复生成，返回 null。
     */
    private AlertRecord createRiskAlert(Long patientId, CrisisGuard.Result risk) {
        if (patientId == null) {
            return null;
        }
        Long exists = alertRecordMapper.selectCount(new LambdaQueryWrapper<AlertRecord>()
                .eq(AlertRecord::getPatientId, patientId)
                .eq(AlertRecord::getAlertType, 3)
                .eq(AlertRecord::getHandleStatus, 0)
                .ge(AlertRecord::getCreateTime, LocalDateTime.now().minusHours(2)));
        if (exists != null && exists > 0) {
            return null;
        }
        Patient patient = patientMapper.selectById(patientId);
        if (patient == null) {
            return null;
        }
        AlertRecord alert = new AlertRecord();
        alert.setAlertType(3);
        alert.setPatientId(patientId);
        alert.setConsultantId(patient.getCurrentConsultantId());
        // 两类风险处置动作完全不同：眼部急症要推就医，自伤要推安全核实
        alert.setAlertContent(risk.kind() == CrisisGuard.Kind.EYE_EMERGENCY
                ? "AI 对话中检测到眼部急症信号（命中：" + risk.keyword() + "），请立即联系患者并指引就近眼科急诊。"
                : "AI 对话中检测到自伤/自杀风险表达（命中：" + risk.keyword() + "），请立即人工介入并核实安全状况。");
        alert.setAlertLevel(3);
        alert.setHandleStatus(0);
        alert.setCreateTime(LocalDateTime.now());
        alertRecordMapper.insert(alert);
        return alert;
    }

    private AiConversation getConversationOrThrow(Long id) {
        if (id == null) {
            throw new RuntimeException("会话 ID 不能为空");
        }
        AiConversation conversation = conversationMapper.selectById(id);
        if (conversation == null) {
            throw new RuntimeException("会话不存在");
        }
        checkConversationPermission(conversation);
        return conversation;
    }

    /**
     * 会话可见性：本人 / 管理员 / 名下患者的顾问与医生
     */
    private void checkConversationPermission(AiConversation conversation) {
        Long userId = UserContext.getUserId();
        Integer role = UserContext.getRole();
        if (role != null && role == ROLE_ADMIN) {
            return;
        }
        if (userId != null && userId.equals(conversation.getUserId())) {
            return;
        }
        if (role != null && (role == ROLE_CONSULTANT || role == ROLE_DOCTOR) && belongsToMyPatient(conversation)) {
            return;
        }
        throw BizException.forbidden("无权访问该会话");
    }

    private boolean belongsToMyPatient(AiConversation conversation) {
        Long userId = UserContext.getUserId();
        Integer role = UserContext.getRole();
        LambdaQueryWrapper<Patient> wrapper = new LambdaQueryWrapper<>();
        if (conversation.getPatientId() != null) {
            wrapper.eq(Patient::getId, conversation.getPatientId());
        } else if (conversation.getUserId() != null) {
            wrapper.eq(Patient::getUserId, conversation.getUserId());
        } else {
            return false;
        }
        if (role != null && role == ROLE_CONSULTANT) {
            wrapper.eq(Patient::getCurrentConsultantId, userId);
        } else {
            wrapper.eq(Patient::getCurrentDoctorId, userId);
        }
        Long count = patientMapper.selectCount(wrapper);
        return count != null && count > 0;
    }

    private List<AiConversationVO> toConversationVOList(List<AiConversation> list) {
        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }
        List<AiConversationVO> voList = new ArrayList<>(list.size());
        Map<Long, String> patientNames = new HashMap<>();
        for (AiConversation conversation : list) {
            AiConversationVO vo = new AiConversationVO();
            vo.setId(conversation.getId());
            vo.setTitle(conversation.getTitle());
            vo.setPatientId(conversation.getPatientId());
            if (conversation.getPatientId() != null) {
                String name = patientNames.computeIfAbsent(conversation.getPatientId(), pid -> {
                    Patient patient = patientMapper.selectById(pid);
                    return patient == null ? null : patient.getRealName();
                });
                vo.setPatientName(name);
            }
            vo.setTopic(conversation.getTopic());
            vo.setTopicName(topicClassifier.topicName(conversation.getTopic()));
            vo.setStatus(conversation.getStatus());
            vo.setStatusName(statusName(conversation.getStatus()));
            vo.setMessageCount(conversation.getMessageCount());
            vo.setLastMessage(conversation.getLastMessage());
            vo.setLastTime(conversation.getLastTime());
            vo.setCreateTime(conversation.getCreateTime());
            voList.add(vo);
        }
        return voList;
    }

    private String statusName(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case STATUS_ACTIVE -> "进行中";
            case STATUS_TRANSFERRED -> "已转人工";
            case STATUS_CLOSED -> "已结束";
            default -> "未知";
        };
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max) + "…";
    }
}
