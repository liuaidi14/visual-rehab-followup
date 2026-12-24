package backend.rag;

import backend.entity.KbChunk;
import backend.mapper.KbChunkMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 关键词（字面）通道：中文二元组覆盖率 + 标准问重合加权。
 *
 * <p>不做分词、不引第三方词典：知识库只有百级 chunk，全量内存打分即可（毫秒级），
 * 作用是兜住"标准问原句/关键词"类强信号，与向量通道形成互补。</p>
 */
@Component
public class LexicalSearcher {

    public record LexMatch(KbChunk chunk, double score, int rank) {
    }

    @Autowired
    private KbChunkMapper chunkMapper;

    public List<LexMatch> search(String query, int limit) {
        List<LexMatch> result = new ArrayList<>();
        if (query == null || query.isBlank()) {
            return result;
        }
        Set<String> qGrams = bigrams(query);
        if (qGrams.isEmpty()) {
            return result;
        }
        List<KbChunk> chunks = chunkMapper.selectList(new LambdaQueryWrapper<KbChunk>()
                .eq(KbChunk::getEnabled, 1)
                .last("LIMIT 2000"));
        String q = normalize(query);
        List<double[]> scored = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            KbChunk c = chunks.get(i);
            String question = c.getQuestion() == null ? "" : normalize(c.getQuestion());
            Set<String> docGrams = bigrams(question + " " + (c.getContent() == null ? "" : c.getContent()));
            int overlap = 0;
            for (String g : qGrams) {
                if (docGrams.contains(g)) {
                    overlap++;
                }
            }
            double coverage = overlap * 1.0 / qGrams.size();
            double exact = 0;
            if (!question.isEmpty() && (question.contains(q) || q.contains(question))) {
                exact = 0.25;
            } else if (!question.isEmpty()) {
                Set<String> qSet = bigrams(question);
                int hit = 0;
                for (String g : qGrams) {
                    if (qSet.contains(g)) {
                        hit++;
                    }
                }
                exact = Math.min(0.15, hit * 0.15 / Math.max(1, qSet.size()));
            }
            double score = Math.min(1.0, coverage * 0.85 + exact);
            if (score >= 0.06) {
                scored.add(new double[]{i, score});
            }
        }
        scored.sort((a, b) -> Double.compare(b[1], a[1]));
        int n = Math.min(Math.max(1, limit), scored.size());
        for (int r = 0; r < n; r++) {
            KbChunk c = chunks.get((int) scored.get(r)[0]);
            result.add(new LexMatch(c, scored.get(r)[1], r + 1));
        }
        return result;
    }

    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String lower = s.toLowerCase();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    static Set<String> bigrams(String s) {
        String t = normalize(s);
        Set<String> set = new HashSet<>();
        for (int i = 0; i + 2 <= t.length(); i++) {
            set.add(t.substring(i, i + 2));
        }
        return set;
    }
}
