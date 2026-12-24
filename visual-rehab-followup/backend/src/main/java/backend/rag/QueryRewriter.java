package backend.rag;

import backend.ai.LlmClient;
import backend.ai.LlmMessage;
import backend.ai.LlmResult;
import backend.dto.RagSearchRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 自适应查询改写：只在向量置信度低时触发，让口语化提问（"娃眼屎多"）扩成更书面的检索词。
 */
@Component
public class QueryRewriter {

    private static final Logger log = LoggerFactory.getLogger(QueryRewriter.class);

    private static final String SYSTEM = """
            你是视觉康复知识库的检索查询改写助手。把家长的提问改写成更利于检索《0～6岁儿童眼保健及视力检查健康指导要点》的短查询：
            - 输出 2 行，每行一条，不要编号、不要解释、不要引号；
            - 每条不超过 30 个字；
            - 第一条用更书面的同义表达，第二条补充最可能对应的症状/场景关键词（如月龄、检查项目、异常表现）；
            - 不要编造原文没有的医学结论。""";

    @Autowired
    private LlmClient llmClient;

    public boolean available() {
        return llmClient != null && llmClient.available();
    }

    public List<String> rewrite(String query, int maxQueries) {
        List<String> out = new ArrayList<>();
        if (!available() || query == null || query.isBlank() || maxQueries <= 0) {
            return out;
        }
        try {
            LlmResult r = llmClient.chat(
                    List.of(LlmMessage.system(SYSTEM), LlmMessage.user(query)),
                    0.2, 120);
            LinkedHashSet<String> seen = new LinkedHashSet<>();
            seen.add(query.trim());
            for (String line : r.content().split("\\r?\\n")) {
                String s = line.replaceAll("^[0-9.、)）-]+\\s*", "")
                        .replaceAll("^[\"“”'‘’]+|[\"“”'‘’]+$", "")
                        .trim();
                if (s.length() >= 4 && s.length() <= 60 && !seen.contains(s)) {
                    seen.add(s);
                    out.add(s);
                    if (out.size() >= maxQueries) {
                        break;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("查询改写失败，跳过改写通道：{}", e.getMessage());
            return new ArrayList<>();
        }
        return out;
    }
}
