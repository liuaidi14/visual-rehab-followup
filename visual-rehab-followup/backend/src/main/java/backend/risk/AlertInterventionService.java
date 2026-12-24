package backend.risk;

import backend.ai.LlmClient;
import backend.ai.LlmMessage;
import backend.ai.LlmResult;
import backend.entity.AlertIntervention;
import backend.entity.AlertRecord;
import backend.entity.Patient;
import backend.mapper.AlertInterventionMapper;
import backend.rag.RagSearchOptions;
import backend.rag.RetrievalResult;
import backend.rag.RetrievalService;
import backend.rag.RetrievedChunk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 预警 → RAG 个性化干预建议（闭环钩子）。
 *
 * <p>查询串由"规则 + 风险因子短板 + 病种"拼成，走与问答相同的混合检索；
 * 有可用片段时优先让大模型在闭卷约束下生成 2-3 条可执行建议，失败则退化为
 * "摘要片段要点 + [n]"的模板；无向量库/无命中时用按短板匹配的固定模板。
 * 无论哪种情况都落 alert_interventions，前端预警卡片可展开查看依据。</p>
 */
@Service
public class AlertInterventionService {

    private static final Logger log = LoggerFactory.getLogger(AlertInterventionService.class);

    private static final String SYSTEM = """
            你是视觉康复随访系统的干预建议助手。请只依据给出的知识片段，为随访顾问生成 2-3 条家长今天就能执行的干预建议：
            - 每条一句话、不超过 40 字，句末用 [n] 标注来源编号（编号只能来自给出的片段序号）；
            - 不得下诊断、不得调整药物、不得承诺疗效；
            - 片段没有覆盖的部分，只给通用沟通/跟进建议，不要编造；
            - 总字数不超过 140 字，不要标题、不要加粗。""";

    @Autowired
    private RetrievalService retrievalService;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private AlertInterventionMapper interventionMapper;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 为一条预警生成并落库干预建议；内部兜底，不向外抛异常
     */
    public AlertIntervention generate(AlertRecord alert, Patient patient, AdherenceRiskScorer.Assessment assessment) {
        try {
            String query = buildQuery(alert, patient, assessment);
            List<RetrievedChunk> chunks = new ArrayList<>();
            boolean ragUsed = false;
            if (retrievalService.vectorAvailable()) {
                RagSearchOptions options = RagSearchOptions.builder()
                        .mode("hybrid")
                        .topK(3)
                        .patientAgeMonths(ageMonths(patient))
                        .disease(patient == null ? null : patient.getPrimaryDisease())
                        .topic(1)
                        .build();
                RetrievalResult rr = retrievalService.retrieve(query, options);
                if (rr.hit() && !rr.chunks().isEmpty()) {
                    chunks = rr.chunks();
                    ragUsed = true;
                }
            }

            String suggestion;
            String source;
            if (ragUsed) {
                suggestion = llmClient.available()
                        ? llmSuggest(alert, patient, assessment, chunks)
                        : null;
                if (suggestion == null || suggestion.isBlank()) {
                    suggestion = extractSuggestions(chunks);
                }
                source = "rag";
            } else {
                suggestion = templateByFactors(alert, assessment);
                source = "rule";
            }

            AlertIntervention entity = new AlertIntervention();
            entity.setAlertId(alert.getId());
            entity.setPatientId(patient == null ? null : patient.getId());
            entity.setQueryText(query);
            entity.setSuggestion(suggestion);
            entity.setRefsJson(writeRefs(chunks));
            entity.setSource(source);
            entity.setCreateTime(LocalDateTime.now());
            interventionMapper.insert(entity);
            return entity;
        } catch (Exception e) {
            log.warn("生成预警干预建议失败 alertId={}：{}", alert.getId(), e.getMessage());
            return null;
        }
    }

    private String buildQuery(AlertRecord alert, Patient patient, AdherenceRiskScorer.Assessment a) {
        List<String> parts = new ArrayList<>();
        String rule = alert.getRuleCode() == null ? "" : alert.getRuleCode();
        switch (rule) {
            case "CHECKIN_POOR_DAY" -> parts.add("当天训练或遮盖没有完成 孩子不配合 家长怎么引导");
            case "ADHERENCE_RISK" -> {
                Set<String> top = topFactors(a, 2);
                Map<String, String> phrases = Map.of(
                        "avg", "训练依从性下降 坚持不下来",
                        "trend", "训练依从性持续下滑 家长督促",
                        "miss", "每天打卡坚持不了 总是漏打卡",
                        "badItem", "遮盖训练没有做 孩子不愿意戴眼罩",
                        "overdue", "复查随访逾期 按时复查",
                        "scale", "孩子抗拒训练 情绪抵触");
                for (String code : top) {
                    parts.add(phrases.getOrDefault(code, "训练依从性差 家长配合"));
                }
                if (parts.isEmpty()) {
                    parts.add("训练依从性差 家长怎么配合");
                }
            }
            case "CRISIS_GUARD" -> parts.add("情绪危机 心理支持 转人工跟进");
            case "LOST_30D" -> parts.add("随访失联 联系家长 复查提醒");
            default -> parts.add("训练依从性 家长配合");
        }
        if (patient != null && patient.getPrimaryDisease() != null && !patient.getPrimaryDisease().isBlank()) {
            parts.add(patient.getPrimaryDisease());
        }
        String q = String.join("，", parts);
        return q.length() > 200 ? q.substring(0, 200) : q;
    }

    private Set<String> topFactors(AdherenceRiskScorer.Assessment a, int n) {
        if (a == null || a.factors == null) {
            return Set.of();
        }
        return a.factors.stream()
                .filter(f -> f.contribution() >= 1.0)
                .sorted((x, y) -> Double.compare(y.contribution(), x.contribution()))
                .limit(n)
                .map(AdherenceRiskScorer.Factor::code)
                .collect(Collectors.toSet());
    }

    private String llmSuggest(AlertRecord alert, Patient patient,
                              AdherenceRiskScorer.Assessment a, List<RetrievedChunk> chunks) {
        try {
            StringBuilder user = new StringBuilder();
            user.append("预警：").append(a != null && !a.summary.isBlank() ? a.summary : alert.getAlertContent()).append('\n');
            if (patient != null && patient.getPrimaryDisease() != null) {
                user.append("病种：").append(patient.getPrimaryDisease()).append('\n');
            }
            user.append("知识片段：\n");
            int i = 1;
            for (RetrievedChunk c : chunks) {
                user.append('[').append(i++).append("] ").append(c.promptText(260)).append('\n');
            }
            LlmResult r = llmClient.chat(List.of(LlmMessage.system(SYSTEM), LlmMessage.user(user.toString())), 0.3, 220);
            return r.content();
        } catch (Exception e) {
            log.warn("干预建议 LLM 生成失败，改用片段摘要：{}", e.getMessage());
            return null;
        }
    }

    private String extractSuggestions(List<RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder("建议参考知识库要点：\n");
        int i = 1;
        for (RetrievedChunk c : chunks) {
            String text = c.getContent() == null ? "" : c.getContent().replaceAll("\\s+", " ").trim();
            if (text.length() > 90) {
                text = text.substring(0, 90) + "…";
            }
            sb.append('[').append(i++).append("] ").append(text).append('\n');
        }
        return sb.toString().trim();
    }

    private String templateByFactors(AlertRecord alert, AdherenceRiskScorer.Assessment a) {
        List<String> items = new ArrayList<>();
        Set<String> codes = topFactors(a, 4);
        if (codes.contains("avg") || codes.contains("trend")) {
            items.add("先电话联系家长，找出最难坚持的环节（时长、孩子抗拒或家长时间），把训练量降到能完成的水平。");
        }
        if (codes.contains("badItem")) {
            items.add("重点确认遮盖是否真正遮住好眼、时段是否安排在孩子喜欢的活动时，可拆成 2-3 段完成。");
        }
        if (codes.contains("miss")) {
            items.add("约定每天固定时间打卡，完成后立即记录，降低漏记与遗忘。");
        }
        if (codes.contains("overdue")) {
            items.add("核对下次复查日期，未预约的当天协助约上，并提醒复查要带旧验光单和正在用的眼镜/眼罩。");
        }
        if (codes.contains("scale")) {
            items.add("量表自评偏负向，先倾听家长和孩子的困难，必要时请医生一起解释训练意义。");
        }
        if (items.isEmpty()) {
            if ("CHECKIN_POOR_DAY".equals(alert.getRuleCode())) {
                items.add("当天联系家长确认训练/遮盖未完成的原因，先解决孩子抗拒或家长时间冲突，再约定明天可完成的小目标。");
            } else if ("CRISIS_GUARD".equals(alert.getRuleCode())) {
                items.add("按危机处置流程立即人工介入，核实安全状况，必要时协助联系就医或心理援助热线 12356。");
            } else if ("LOST_30D".equals(alert.getRuleCode())) {
                items.add("电话联系家长了解近况，说明随访与复查的必要性，并重新约定下一次随访时间。");
            } else {
                items.add("先联系家长了解近一周执行情况，再结合训练方案给出今天就能完成的小目标。");
            }
        }
        return String.join("\n", items.subList(0, Math.min(3, items.size())));
    }

    private String writeRefs(List<RetrievedChunk> chunks) {
        try {
            List<Map<String, Object>> refs = new ArrayList<>();
            int i = 1;
            for (RetrievedChunk c : chunks) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("chunkId", c.getChunkId());
                m.put("code", c.getQaCode());
                m.put("title", c.getQuestion() != null && !c.getQuestion().isBlank() ? c.getQuestion()
                        : (c.getContent() == null ? "知识片段" : c.getContent().substring(0, Math.min(24, c.getContent().length()))));
                m.put("score", c.getScore());
                refs.add(m);
                i++;
            }
            return refs.isEmpty() ? null : objectMapper.writeValueAsString(refs);
        } catch (Exception e) {
            return null;
        }
    }

    private Integer ageMonths(Patient p) {
        if (p == null || p.getBirthDate() == null || p.getBirthDate().isAfter(LocalDate.now())) {
            return null;
        }
        Period period = Period.between(p.getBirthDate(), LocalDate.now());
        return period.getYears() * 12 + period.getMonths();
    }
}
