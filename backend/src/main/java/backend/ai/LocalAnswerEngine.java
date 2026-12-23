package backend.ai;

import backend.entity.AiFaq;
import backend.mapper.AiFaqMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 本地知识库问答引擎（降级通道）。
 *
 * <p>两种场景使用：</p>
 * <ol>
 *   <li>没有配置 DASHSCOPE_API_KEY，或百炼调用失败（网络、限流、欠费）；</li>
 *   <li>作为大模型的检索增强来源，命中 FAQ 时把标准答案拼进 system prompt。</li>
 * </ol>
 *
 * <p>检索策略：知识库规模在"几百条"量级，直接全量取回内存打分，比拼 LIKE 召回更准也更快 ——
 * 早期版本按话题先筛候选，导致"问停药但被判成生活类"时召不回正确条目，这里改为全量打分。</p>
 */
@Component
public class LocalAnswerEngine {

    /** 判定为"命中"的最低得分：至少要命中一个关键词 */
    private static final int HIT_SCORE = 10;

    /** 单次候选上限，防止知识库异常膨胀时把内存打满 */
    private static final int MAX_CANDIDATES = 500;

    @Autowired
    private AiFaqMapper faqMapper;

    /**
     * 一次召回结果
     *
     * @param faq   命中的 FAQ，未命中为 null
     * @param score 命中得分
     */
    public record Match(AiFaq faq, int score) {
        public boolean hit() {
            return faq != null && score >= HIT_SCORE;
        }
    }

    /**
     * 召回最匹配的一条 FAQ
     */
    public Match matchOne(String text, Integer topic) {
        List<AiFaq> candidates = candidates();
        AiFaq best = null;
        int bestScore = 0;
        for (AiFaq faq : candidates) {
            int score = score(text, faq, topic);
            if (score > bestScore) {
                bestScore = score;
                best = faq;
            }
        }
        return new Match(best, bestScore);
    }

    /**
     * 召回多条高分 FAQ，给大模型做检索增强
     */
    public List<AiFaq> recallForPrompt(String text, Integer topic, int topN) {
        List<AiFaq> candidates = candidates();
        List<Scored> scored = new ArrayList<>();
        for (AiFaq faq : candidates) {
            int score = score(text, faq, topic);
            if (score > 0) {
                scored.add(new Scored(faq, score));
            }
        }
        scored.sort((a, b) -> Integer.compare(b.score, a.score));
        List<AiFaq> result = new ArrayList<>();
        for (Scored item : scored) {
            result.add(item.faq);
            if (result.size() >= Math.max(1, topN)) {
                break;
            }
        }
        return result;
    }

    /**
     * 生成降级回复：命中 FAQ 用标准答案，否则给结构化引导
     */
    public String answer(String text, Integer topic, Match match) {
        if (match.hit()) {
            faqMapper.increaseHit(match.faq().getId());
            return match.faq().getAnswer()
                    + "\n\n————\n以上内容来自平台知识库。如果你说的是别的情况，可以再补充一句，或者点「转人工」找你的随访顾问。";
        }
        return topicFallback(topic);
    }

    /**
     * 未命中时的兜底话术：给出方向 + 明确的下一步
     */
    private String topicFallback(Integer topic) {
        String head = "我暂时没有在你这个问题上找到标准答复，先给你几个通用方向，你看看哪个更接近：\n\n";
        String tail = "\n\n如果你想聊的是更具体的情况，可以再补充一点细节（孩子多大、什么诊断、"
                + "现在在做哪些训练、坚持了多久）。需要专业判断的话，建议点「转人工」，你的随访顾问会接手。";

        if (topic == null) {
            return head
                    + "1. 训练相关：遮盖时长、训练项目、孩子不配合，都可以具体说说现在怎么安排的。\n"
                    + "2. 用眼习惯：读写距离、每天电子屏时间、户外时长，这三项影响最大。\n"
                    + "3. 复查与配镜：预约、验光单、换镜、报销流程可以在「我的随访 / 我的档案」里办。"
                    + tail;
        }
        return switch (topic) {
            case TopicClassifier.TOPIC_PSYCH -> head
                    + "1. 先说清楚卡在哪：是孩子哭闹不肯戴，还是家里人对训练方案有分歧？\n"
                    + "2. 把「必须做完」拆成「先做 10 分钟」，完成就具体表扬，比讲道理管用。\n"
                    + "3. 如果亲子冲突已经很频繁，可以在随访时跟顾问说，让医生一起帮忙解释。"
                    + tail;
            case TopicClassifier.TOPIC_AFFAIR -> head
                    + "1. 复查预约 / 改约：在「我的随访」选择时间，或直接联系随访顾问。\n"
                    + "2. 验光单与病历：在「我的档案 → 病历资料」上传，支持图片和 PDF。\n"
                    + "3. 视力与训练记录：在「我的档案 → 量表」按提示记录，趋势图会自动生成。"
                    + tail;
            case TopicClassifier.TOPIC_TRAINING -> head
                    + "1. 遮盖是弱视训练的核心：按医生给的时长做，中间可以分段，但不要整段跳过。\n"
                    + "2. 孩子摘眼罩多半是「看不见好眼不舒服」或「怕被同学说」，先解决这两个原因。\n"
                    + "3. 训练效果看的是 1-3 个月的矫正视力趋势，不要按天比较，容易误判成没效果。"
                    + tail;
            case TopicClassifier.TOPIC_LIFE -> head
                    + "1. 户外每天 2 小时是近视防控里证据最扎实的一条，可以拆成上下学路上和课间。\n"
                    + "2. 读写做到「一尺一拳一寸」，连续近距离用眼 20 分钟看远处 20 秒。\n"
                    + "3. 电子屏单次不超过 20 分钟，屏幕距离保持 50 厘米以上，睡前 1 小时不用。"
                    + tail;
            default -> head + tail;
        };
    }

    /**
     * 取全部启用条目，按优先级排序
     */
    private List<AiFaq> candidates() {
        return faqMapper.selectList(new LambdaQueryWrapper<AiFaq>()
                .eq(AiFaq::getStatus, 1)
                .orderByDesc(AiFaq::getPriority)
                .orderByDesc(AiFaq::getId)
                .last("LIMIT " + MAX_CANDIDATES));
    }

    /**
     * 打分：关键词命中 * 10 + 整句命中 * 20 + 话题匹配 * 5 + 问题相似度（最多 40）
     *
     * <p>加相似度是因为患者很少按标准问题原样提问（"家里人不太理解我的病"
     * 对不上预置关键词"家人不理解"），二元组重合能兜住这类近义改写。</p>
     */
    private int score(String text, AiFaq faq, Integer topic) {
        if (text == null || faq == null) {
            return 0;
        }
        int score = 0;
        if (faq.getQuestion() != null && !faq.getQuestion().isBlank() && text.contains(faq.getQuestion())) {
            score += 20;
        }
        if (faq.getKeywords() != null) {
            for (String kw : faq.getKeywords().split("[,，]")) {
                String k = kw.trim();
                if (!k.isEmpty() && text.contains(k)) {
                    score += 10;
                }
            }
        }
        if (topic != null && topic.equals(faq.getCategory())) {
            score += 5;
        }
        int overlap = bigramOverlap(text, faq.getQuestion());
        if (overlap >= 2) {
            score += Math.min(overlap * 4, 40);
        }
        return score;
    }

    /**
     * 字符二元组重合数（中文短文本的轻量相似度，无需分词依赖）
     */
    private int bigramOverlap(String a, String b) {
        if (a == null || b == null || a.length() < 2 || b.length() < 2) {
            return 0;
        }
        Set<String> questionGrams = new HashSet<>();
        for (int i = 0; i + 2 <= b.length(); i++) {
            questionGrams.add(b.substring(i, i + 2));
        }
        Set<String> hitGrams = new HashSet<>();
        for (int i = 0; i + 2 <= a.length(); i++) {
            String gram = a.substring(i, i + 2);
            if (questionGrams.contains(gram)) {
                hitGrams.add(gram);
            }
        }
        return hitGrams.size();
    }

    /**
     * 中间排序结构
     */
    private record Scored(AiFaq faq, int score) {
    }
}
