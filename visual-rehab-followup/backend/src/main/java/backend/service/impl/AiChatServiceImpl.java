package backend.service.impl;

import backend.ai.AiStreamHandler;
import backend.ai.CrisisGuard;
import backend.ai.LlmClient;
import backend.ai.LlmException;
import backend.ai.LlmMessage;
import backend.ai.LlmResult;
import backend.ai.LocalAnswerEngine;
import backend.ai.SystemPrompt;
import backend.ai.TopicClassifier;
import backend.common.BizException;
import backend.common.UserContext;
import backend.config.AiProperties;
import backend.dto.AiChatRequest;
import backend.dto.AiChatResponse;
import backend.dto.AiConversationQueryRequest;
import backend.dto.AiConversationVO;
import backend.dto.AiFeedbackRequest;
import backend.dto.AiMessageVO;
import backend.dto.CitationVO;
import backend.dto.PageResult;
import backend.entity.AiAnswerFeedback;
import backend.entity.AiConversation;
import backend.entity.AiFaq;
import backend.entity.AiMessage;
import backend.entity.AiMessageReference;
import backend.entity.AlertRecord;
import backend.entity.Patient;
import backend.entity.RagQueryLog;
import backend.mapper.AiAnswerFeedbackMapper;
import backend.mapper.AiConversationMapper;
import backend.mapper.AiFaqMapper;
import backend.mapper.AiMessageMapper;
import backend.mapper.AiMessageReferenceMapper;
import backend.mapper.AlertRecordMapper;
import backend.mapper.PatientMapper;
import backend.mapper.RagQueryLogMapper;
import backend.rag.RagSearchOptions;
import backend.rag.RagTrace;
import backend.rag.RetrievalResult;
import backend.rag.RetrievalService;
import backend.rag.RetrievedChunk;
import backend.service.AiChatService;
import backend.service.KbService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 康复助手实现。
 *
 * <p>核心流程：风险识别 → 话题分类 → RAG 混合检索（Spring AI + pgvector）→ 闭卷生成/拒答 →
 * 引用与检索日志落库；任何一步不可用时回退旧的关键词 FAQ + 本地兜底链路。</p>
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

    private static final String REFUSAL_REPLY =
            "平台知识库目前没有收录这个问题的可靠依据，我不能凭空给你结论。"
                    + "如果孩子正在做视觉康复训练，建议把具体情况告诉随访医生或点「转人工」，由顾问协助确认；"
                    + "涉及检查结果、训练方案调整的，请以面诊医生意见为准。";

    private static final Pattern CITATION_PATTERN = Pattern.compile("\\[(\\d{1,2})]|【(\\d{1,2})】");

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
    private AiMessageReferenceMapper referenceMapper;

    @Autowired
    private RagQueryLogMapper ragQueryLogMapper;

    @Autowired
    private AiAnswerFeedbackMapper feedbackMapper;

    @Autowired
    private AiProperties aiProperties;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private CrisisGuard crisisGuard;

    @Autowired
    private TopicClassifier topicClassifier;

    @Autowired
    private LocalAnswerEngine localAnswerEngine;

    @Autowired
    private SystemPrompt systemPrompt;

    @Autowired
    private RetrievalService retrievalService;

    @Autowired
    private KbService kbService;

    @Autowired
    private backend.ws.WorkbenchPushService workbenchPushService;

    private final ObjectMapper objectMapper = new ObjectMapper();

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
        response.setCitations(answer.citations());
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
        done.put("citations", answer.citations());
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
                          List<String> references, int promptTokens, int completionTokens,
                          List<CitationVO> citations, List<RetrievedChunk> retrieved,
                          RagTrace ragTrace, String refuseReason) {

        static Answer legacy(String reply, String source, Long refFaqId, List<String> references,
                             int promptTokens, int completionTokens) {
            return new Answer(reply, source, refFaqId, references, promptTokens, completionTokens,
                    new ArrayList<>(), List.of(), null, null);
        }

        static Answer refusal(String reply, RagTrace trace, String refuseReason) {
            return new Answer(reply, "rule", null, new ArrayList<>(), 0, 0,
                    new ArrayList<>(), List.of(), trace, refuseReason);
        }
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

        // 风险识别优先于一切正常回答（风险原文不送 embedding）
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
            return Answer.legacy(reply, "rule", null, new ArrayList<>(), 0, 0);
        }

        final boolean[] emitted = {false};
        final Consumer<String> out = sink == null ? null : piece -> {
            emitted[0] = true;
            sink.accept(piece);
        };

        // ---------------- ① RAG 主链路：Spring AI Embedding + pgvector 混合检索 ----------------
        if (aiProperties.ragOnline() && retrievalService.vectorAvailable()) {
            RagSearchOptions options = RagSearchOptions.chatDefaults(
                    ageMonths(prepared.patient()),
                    prepared.patient() == null ? null : prepared.patient().getPrimaryDisease(),
                    prepared.topic());
            RetrievalResult rr = retrievalService.retrieve(content, options);
            RagTrace trace = rr.trace();
            if (rr.hit() && !rr.chunks().isEmpty()) {
                List<RetrievedChunk> chunks = rr.chunks();
                List<String> titles = new ArrayList<>();
                for (RetrievedChunk c : chunks) {
                    titles.add(titleOf(c));
                }
                if (llmClient.available()) {
                    try {
                        List<LlmMessage> messages = buildRagMessages(prepared, content, chunks);
                        double temp = aiProperties.getRag().getTemperature();
                        int maxTokens = Math.max(300, aiProperties.getMaxTokens());
                        if (sink == null) {
                            LlmResult result = llmClient.chat(messages, temp, maxTokens);
                            List<CitationVO> citations = buildCitations(result.content(), chunks);
                            return new Answer(result.content(), "rag", null, titles,
                                    result.promptTokens(), result.completionTokens(),
                                    citations, chunks, trace, null);
                        }
                        LlmResult result = llmClient.chatStream(messages, temp, maxTokens, out);
                        List<CitationVO> citations = buildCitations(result.content(), chunks);
                        return new Answer(result.content(), "rag", null, titles,
                                result.promptTokens(), result.completionTokens(),
                                citations, chunks, trace, null);
                    } catch (LlmException e) {
                        log.warn("RAG 生成失败：{}", e.getMessage());
                        if (emitted[0]) {
                            // 已经输出了一部分，不再拼接另一份答案，避免"半段大模型 + 半段本地"
                            throw new RuntimeException("生成中断，请重试");
                        }
                    }
                }
                // 模型不可用/失败且尚未输出：落到下方旧链路（本地 FAQ 兜底）
            } else {
                String reply = REFUSAL_REPLY;
                emit(sink, reply);
                return Answer.refusal(reply, trace,
                        rr.refuseReason() == null ? "none" : rr.refuseReason());
            }
        }

        // ---------------- ② 旧链路（关键词 FAQ + 本地兜底 / 兼容降级） ----------------
        List<AiFaq> refs = localAnswerEngine.recallForPrompt(content, prepared.topic(), aiProperties.getFaqTop());
        List<String> titles = new ArrayList<>();
        for (AiFaq faq : refs) {
            titles.add(faq.getQuestion());
        }

        if (llmClient.available()) {
            try {
                List<LlmMessage> messages = buildMessages(prepared.conversation(), content, prepared.topic(),
                        refs, prepared.hasConsultant(), prepared.patient(), prepared.userMessage().getId());
                if (sink == null) {
                    LlmResult result = llmClient.chat(messages);
                    return Answer.legacy(result.content(), "bailian", null, titles,
                            result.promptTokens(), result.completionTokens());
                }
                LlmResult result = llmClient.chatStream(messages, out);
                return Answer.legacy(result.content(), "bailian", null, titles,
                        result.promptTokens(), result.completionTokens());
            } catch (LlmException e) {
                log.warn("大模型调用失败，降级本地知识库：{}", e.getMessage());
                if (emitted[0]) {
                    throw new RuntimeException("生成中断，请重试");
                }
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
        streamLocally(out, reply);
        return Answer.legacy(reply, source, refFaqId, titles, 0, 0);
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

        // 引用与检索日志（RAG 链路）
        saveCitations(replyMessage.getId(), answer);
        saveRagLog(prepared, answer, replyMessage.getId(), costMs);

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
     * 旧版消息组装：system（内含 FAQ）+ 最近若干轮历史 + 本轮问题
     */
    private List<LlmMessage> buildMessages(AiConversation conversation, String content, Integer topic,
                                           List<AiFaq> references, boolean hasConsultant, Patient patient,
                                           Long beforeMessageId) {
        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(
                systemPrompt.build(topic, references, hasConsultant, patientBrief(patient))));
        appendHistory(messages, conversation, beforeMessageId);
        messages.add(LlmMessage.user(content));
        return messages;
    }

    /**
     * RAG 消息组装：system（严格闭卷 + 检索片段）+ 最近若干轮历史 + 本轮问题
     */
    private List<LlmMessage> buildRagMessages(Prepared prepared, String content, List<RetrievedChunk> chunks) {
        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(systemPrompt.buildWithChunks(prepared.topic(), chunks,
                prepared.hasConsultant(), patientBrief(prepared.patient()))));
        appendHistory(messages, prepared.conversation(), prepared.userMessage().getId());
        messages.add(LlmMessage.user(content));
        return messages;
    }

    private void appendHistory(List<LlmMessage> messages, AiConversation conversation, Long beforeMessageId) {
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
    }

    // ==========================================================
    // 引用 / 日志
    // ==========================================================

    private List<CitationVO> buildCitations(String reply, List<RetrievedChunk> chunks) {
        Set<Integer> citedIdx = new HashSet<>();
        if (reply != null) {
            Matcher m = CITATION_PATTERN.matcher(reply);
            while (m.find()) {
                String g = m.group(1) != null ? m.group(1) : m.group(2);
                try {
                    int idx = Integer.parseInt(g);
                    if (idx >= 1 && idx <= chunks.size()) {
                        citedIdx.add(idx);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        List<CitationVO> list = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk c = chunks.get(i);
            CitationVO vo = new CitationVO();
            vo.setChunkId(c.getChunkId());
            vo.setCiteIndex(i + 1);
            vo.setTitle(titleOf(c));
            vo.setSourceTitle(c.getSourceTitle());
            vo.setSnippet(snippet(c.getContent(), 300));
            vo.setScore(c.getScore());
            vo.setOrigin(c.getOrigin());
            vo.setCited(citedIdx.contains(i + 1));
            list.add(vo);
        }
        return list;
    }

    private void saveCitations(Long messageId, Answer answer) {
        if (answer.citations() == null || answer.citations().isEmpty()) {
            return;
        }
        try {
            for (CitationVO c : answer.citations()) {
                AiMessageReference ref = new AiMessageReference();
                ref.setMessageId(messageId);
                ref.setChunkId(c.getChunkId());
                ref.setCiteIndex(c.getCiteIndex());
                ref.setScore(dec(c.getScore()));
                ref.setTitle(c.getTitle());
                ref.setSourceTitle(c.getSourceTitle());
                ref.setSnippet(c.getSnippet());
                ref.setCited(Boolean.TRUE.equals(c.getCited()) ? 1 : 0);
                ref.setOrigin(c.getOrigin());
                ref.setCreateTime(LocalDateTime.now());
                referenceMapper.insert(ref);
            }
        } catch (Exception e) {
            log.warn("保存引用明细失败 messageId={}：{}", messageId, e.getMessage());
        }
    }

    private void saveRagLog(Prepared prepared, Answer answer, Long replyMessageId, int costMs) {
        RagTrace trace = answer.ragTrace();
        if (trace == null) {
            return;
        }
        try {
            RagQueryLog l = new RagQueryLog();
            l.setConversationId(prepared.conversation().getId());
            l.setUserMessageId(prepared.userMessage().getId());
            l.setAssistantMessageId(replyMessageId);
            l.setQueryText(truncate(prepared.userMessage().getContent(), 500));
            l.setRewrittenJson(trace.getRewrite().getQueries().isEmpty() ? null
                    : objectMapper.writeValueAsString(trace.getRewrite().getQueries()));
            l.setMode(trace.getMode());
            l.setDenseTopScore(dec(trace.getDenseTopScore()));
            l.setFinalTopScore(dec(trace.getFinalTopScore()));
            boolean hit = answer.refuseReason() == null && answer.retrieved() != null && !answer.retrieved().isEmpty();
            l.setHit(hit ? 1 : 0);
            l.setRefuseReason(answer.refuseReason());
            if (hit) {
                List<Map<String, Object>> cands = new ArrayList<>();
                for (RetrievedChunk c : answer.retrieved()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("chunkId", c.getChunkId());
                    m.put("code", c.getQaCode());
                    m.put("score", c.getScore());
                    m.put("origin", c.getOrigin());
                    m.put("dense", c.getDenseScore());
                    m.put("lexical", c.getLexicalScore());
                    m.put("rerank", c.getRerankScore());
                    cands.add(m);
                }
                l.setCandidatesJson(objectMapper.writeValueAsString(cands));
            }
            l.setRetrieveMs((int) Math.min(Integer.MAX_VALUE, trace.getRetrieveMs()));
            l.setRewriteMs((int) Math.min(Integer.MAX_VALUE, trace.getRewriteMs()));
            l.setRerankMs((int) Math.min(Integer.MAX_VALUE, trace.getRerankMs()));
            l.setTotalMs(costMs);
            l.setCreateTime(LocalDateTime.now());
            ragQueryLogMapper.insert(l);
        } catch (Exception e) {
            log.warn("写入 RAG 检索日志失败：{}", e.getMessage());
        }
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

        // 批量取引用明细：历史刷新后引用卡片仍可恢复
        Map<Long, List<CitationVO>> refMap = new HashMap<>();
        List<Long> ids = new ArrayList<>();
        for (AiMessage m : messages) {
            if ("assistant".equals(m.getRole())) {
                ids.add(m.getId());
            }
        }
        if (!ids.isEmpty()) {
            List<AiMessageReference> refs = referenceMapper.selectList(new LambdaQueryWrapper<AiMessageReference>()
                    .in(AiMessageReference::getMessageId, ids)
                    .orderByAsc(AiMessageReference::getMessageId)
                    .orderByAsc(AiMessageReference::getCiteIndex));
            for (AiMessageReference r : refs) {
                CitationVO vo = new CitationVO();
                vo.setChunkId(r.getChunkId());
                vo.setCiteIndex(r.getCiteIndex());
                vo.setTitle(r.getTitle());
                vo.setSourceTitle(r.getSourceTitle());
                vo.setSnippet(r.getSnippet());
                vo.setScore(r.getScore() == null ? null : r.getScore().doubleValue());
                vo.setOrigin(r.getOrigin());
                vo.setCited(r.getCited() != null && r.getCited() == 1);
                refMap.computeIfAbsent(r.getMessageId(), k -> new ArrayList<>()).add(vo);
            }
        }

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
            vo.setCitations(refMap.getOrDefault(message.getId(), Collections.emptyList()));
            vo.setCostMs(message.getCostMs());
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
    public void submitFeedback(Long messageId, AiFeedbackRequest request) {
        Long userId = requireLogin();
        if (messageId == null) {
            throw new RuntimeException("消息 ID 不能为空");
        }
        if (request == null || request.getRating() == null
                || (request.getRating() != 1 && request.getRating() != -1)) {
            throw new RuntimeException("rating 只能为 1（有帮助）或 -1（没帮助）");
        }
        AiMessage message = messageMapper.selectById(messageId);
        if (message == null || !"assistant".equals(message.getRole())) {
            throw new RuntimeException("消息不存在");
        }
        // 复用会话权限校验：本人 / 管理员 / 名下患者的顾问医生
        getConversationOrThrow(message.getConversationId());

        AiAnswerFeedback fb = feedbackMapper.selectOne(new LambdaQueryWrapper<AiAnswerFeedback>()
                .eq(AiAnswerFeedback::getMessageId, messageId)
                .eq(AiAnswerFeedback::getUserId, userId)
                .last("LIMIT 1"));
        boolean isNew = fb == null;
        if (isNew) {
            fb = new AiAnswerFeedback();
            fb.setMessageId(messageId);
            fb.setUserId(userId);
            fb.setCreateTime(LocalDateTime.now());
        }
        fb.setRating(request.getRating());
        fb.setTags(truncate(request.getTags(), 250));
        fb.setRemark(truncate(request.getRemark(), 500));
        if (isNew) {
            feedbackMapper.insert(fb);
        } else {
            feedbackMapper.updateById(fb);
        }
    }

    @Override
    public Map<String, Object> status() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("enabled", aiProperties.isEnabled());
        map.put("mode", aiProperties.effectiveMode());
        map.put("model", aiProperties.isConfigured() ? aiProperties.getModel() : null);
        map.put("engine", aiProperties.useBailianEngine() ? "bailian" : "spring-ai");
        map.put("faqCount", faqMapper.selectCount(new LambdaQueryWrapper<AiFaq>().eq(AiFaq::getStatus, 1)));
        map.put("ragEnabled", aiProperties.ragOnline());
        map.put("vectorEnabled", retrievalService.vectorAvailable());
        map.put("kbChunks", kbService.countEnabled());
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
        alert.setRuleCode("CRISIS_GUARD");
        alert.setPatientId(patientId);
        alert.setConsultantId(patient.getCurrentConsultantId());
        // 两类风险处置动作完全不同：眼部急症要推就医，自伤要推安全核实
        alert.setAlertContent(risk.kind() == CrisisGuard.Kind.EYE_EMERGENCY
                ? "AI 对话中检测到眼部急症信号（命中：" + risk.keyword() + "），请立即联系患者并指引就近眼科急诊。"
                : "AI 对话中检测到自伤/自杀风险表达（命中：" + risk.keyword() + "），请立即人工介入并核实安全状况。");
        alert.setEvidenceJson("{\"keyword\":\"" + safeJson(risk.keyword()) + "\",\"kind\":\"" + risk.kind() + "\"}");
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

    private String snippet(String text, int max) {
        if (text == null) {
            return null;
        }
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max);
    }

    private String titleOf(RetrievedChunk c) {
        if (c.getQuestion() != null && !c.getQuestion().isBlank()) {
            return c.getQuestion();
        }
        String text = c.getContent() == null ? "" : c.getContent().replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) {
            return "知识片段";
        }
        return text.length() <= 26 ? text : text.substring(0, 26) + "…";
    }

    private Integer ageMonths(Patient patient) {
        if (patient == null || patient.getBirthDate() == null) {
            return null;
        }
        LocalDate now = LocalDate.now();
        if (patient.getBirthDate().isAfter(now)) {
            return null;
        }
        Period p = Period.between(patient.getBirthDate(), now);
        return p.getYears() * 12 + p.getMonths();
    }

    private static BigDecimal dec(Double v) {
        if (v == null || v.isNaN() || v.isInfinite()) {
            return null;
        }
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP);
    }

    private static String safeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
