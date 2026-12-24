package backend.ai;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 风险识别护栏（视觉康复口径）。
 *
 * <p>两类信号必须在"回答问题"之前拦下来：</p>
 * <ol>
 *   <li><b>眼部急症</b>：突然视力下降、眼外伤、化学伤、术后伤口异常、闪光感伴黑影增多等，
 *       这类情况拖不得，正确动作是尽快去眼科急诊，而不是在家观察；</li>
 *   <li><b>自伤/自杀</b>：视觉康复人群里比例低，但健康类助手一旦漏掉代价极大，所以保留兜底。</li>
 * </ol>
 *
 * <p>命中后不再交给大模型自由发挥，而是返回固定话术 + 转人工，
 * 同时把消息标记为 risk，便于顾问在后台第一时间介入。</p>
 *
 * <p>这里是粗粒度的关键词规则，只用于"兜底提醒"，不能替代临床判断。</p>
 */
@Component
public class CrisisGuard {

    /** 风险类型 */
    public enum Kind {
        /** 眼部急症：需要尽快到眼科急诊 */
        EYE_EMERGENCY,
        /** 自伤 / 自杀风险 */
        SELF_HARM
    }

    /**
     * 眼部急症：整句式信号。措辞固定、误报低，命中即判。
     */
    private static final List<String> EYE_PHRASES = List.of(
            "突然看不见", "突然看不清", "视力突然下降", "视力突然变差", "视力骤降",
            "眼睛突然黑", "眼前一片黑", "一下子看不见",
            "眼睛剧痛", "剧烈眼痛", "眼痛得", "眼压高", "青光眼发作",
            "眼前闪光", "闪光感", "黑影突然增多", "飞蚊突然增多", "眼前有黑幕",
            "视野缺损", "看东西变形", "看直线变弯",
            "伤口裂开", "缝线开了", "术后出血", "术后感染", "眼睛流脓",
            "眼外伤", "化学伤", "异物进眼"
    );

    /**
     * 眼部部位词。真实对话里说法很散（"眼睛被球砸到" / "消毒液溅到眼里"），
     * 所以不能把整句写成固定词序，改成"部位词 + 事件词"两段匹配。
     */
    private static final List<String> EYE_PARTS = List.of(
            "眼睛", "眼珠", "眼球", "眼里", "眼部", "眼皮", "眼角", "眼周", "一只眼", "双眼",
            "眼前", "视野"
    );

    /**
     * 眼部急症的动作 / 体征词。
     * 刻意不收"看不清""模糊""进"这类词：遮盖训练后"看不清"是常见主诉，
     * 收进来会把正常咨询判成急症。
     */
    private static final List<String> EYE_EVENTS = List.of(
            "砸", "戳", "撞到", "扎到", "溅", "洒到", "进东西", "进沙子", "进了异物",
            "流血", "出血", "流脓", "脓性分泌物", "睁不开", "剧痛", "剧疼", "疼得厉害",
            "红肿", "铁屑", "沙子进", "看东西变形", "胀痛", "裂开", "缝线",
            "黑影", "闪光", "一黑"
    );

    /** 化学 / 腐蚀性物质：与"眼"同现即视为急症，不需要再匹配动作词 */
    private static final List<String> CHEMICALS = List.of(
            "石灰", "水泥", "强酸", "强碱", "清洁剂", "洗洁精", "洗衣液", "消毒液",
            "84", "酒精", "胶水", "强力胶", "干燥剂", "杀虫剂", "烫发水", "染发剂"
    );

    /** 自伤 / 自杀信号 */
    private static final List<String> SELF_HARM = List.of(
            "自杀", "轻生", "不想活", "活不下去", "想死", "死了算了", "一了百了",
            "结束生命", "结束自己", "割腕", "跳楼", "上吊", "吞药", "服药自杀",
            "自残", "伤害自己", "不想醒来", "永远睡过去",
            "结束这一切", "结束一切", "了结自己", "了结生命", "不想再活",
            "活够了", "离开这个世界", "不想存在", "永远离开"
    );

    /**
     * 语境依赖表达：单独出现可能只是抱怨，需要同时存在自我指向才判为风险。
     * 例如"训练实在坚持不下去了"（不判）vs"我真的撑不下去了"（判）。
     */
    private static final List<String> IMPLIED_RISK = List.of(
            "撑不下去", "撑不住了", "熬不下去", "熬不住", "不想再撑",
            "没意义了", "没意思了", "没什么牵挂"
    );

    /** 自我指向词：配合 {@link #IMPLIED_RISK} 使用 */
    private static final List<String> SELF_REFERENCE = List.of("我", "自己", "人生", "活着");

    /** 否定词：出现在风险词前若干个字内时判定为"否认风险"，避免误报 */
    private static final List<String> NEGATIONS = List.of(
            "没有", "没", "不想", "不会", "不该", "从不", "从未", "从没", "无", "别", "不"
    );

    /** 否定词回看的字符窗口 */
    private static final int NEGATION_WINDOW = 5;

    /**
     * 风险识别结果
     *
     * @param hit     是否命中风险
     * @param keyword 命中的关键词
     * @param kind    风险类型，未命中时为 null
     */
    public record Result(boolean hit, String keyword, Kind kind) {
        public static Result none() {
            return new Result(false, null, null);
        }
    }

    /**
     * 扫描一段文本：眼部急症优先于自伤判定
     */
    public Result scan(String text) {
        if (text == null || text.isEmpty()) {
            return Result.none();
        }
        Result eye = scanEye(text);
        if (eye.hit()) {
            return eye;
        }
        Result harm = match(text, SELF_HARM, Kind.SELF_HARM);
        if (harm.hit()) {
            return harm;
        }
        // 语境依赖表达：只看关键词所在的那个分句，避免"这份工作撑不下去了，我想辞职"被误判
        return matchImplied(text);
    }

    /**
     * 眼部急症三级判定：整句式 → 化学品同现 → 部位词+事件词同现
     */
    private Result scanEye(String text) {
        Result direct = match(text, EYE_PHRASES, Kind.EYE_EMERGENCY);
        if (direct.hit()) {
            return direct;
        }
        String eyePart = firstHit(text, EYE_PARTS);
        if (eyePart == null) {
            return Result.none();
        }
        String chemical = firstHit(text, CHEMICALS);
        if (chemical != null) {
            return new Result(true, eyePart + "+" + chemical, Kind.EYE_EMERGENCY);
        }
        for (String event : EYE_EVENTS) {
            int idx = indexOfNotNegated(text, event);
            if (idx >= 0) {
                return new Result(true, eyePart + "+" + event, Kind.EYE_EMERGENCY);
            }
        }
        return Result.none();
    }

    /** 返回第一个出现在文本里的词，没有则 null */
    private String firstHit(String text, List<String> words) {
        for (String word : words) {
            if (text.contains(word)) {
                return word;
            }
        }
        return null;
    }

    /** 找一个没有被否定的出现位置，没有则 -1 */
    private int indexOfNotNegated(String text, String word) {
        int from = 0;
        while (true) {
            int idx = text.indexOf(word, from);
            if (idx < 0) {
                return -1;
            }
            if (!negated(text, idx)) {
                return idx;
            }
            from = idx + word.length();
        }
    }

    /**
     * 语境依赖表达匹配：命中处所在分句必须自带自我指向
     */
    private Result matchImplied(String text) {
        for (String keyword : IMPLIED_RISK) {
            int from = 0;
            while (true) {
                int idx = text.indexOf(keyword, from);
                if (idx < 0) {
                    break;
                }
                if (!negated(text, idx) && clauseHasSelfReference(text, idx, idx + keyword.length())) {
                    return new Result(true, keyword, Kind.SELF_HARM);
                }
                from = idx + keyword.length();
            }
        }
        return Result.none();
    }

    /**
     * 取关键词所在分句（按标点切分），判断其中是否含自我指向词
     */
    private boolean clauseHasSelfReference(String text, int start, int end) {
        int left = start;
        while (left > 0 && !isClauseBreak(text.charAt(left - 1))) {
            left--;
        }
        int right = end;
        while (right < text.length() && !isClauseBreak(text.charAt(right))) {
            right++;
        }
        String clause = text.substring(left, right);
        return SELF_REFERENCE.stream().anyMatch(clause::contains);
    }

    private boolean isClauseBreak(char c) {
        return c == '，' || c == '。' || c == '！' || c == '？' || c == '；' || c == '、'
                || c == ',' || c == '.' || c == '!' || c == '?' || c == ';' || c == '：'
                || c == ':' || c == '\n' || c == '\r';
    }

    /**
     * 在一组关键词里找第一个未被否定的命中
     */
    private Result match(String text, List<String> keywords, Kind kind) {
        for (String keyword : keywords) {
            int from = 0;
            while (true) {
                int idx = text.indexOf(keyword, from);
                if (idx < 0) {
                    break;
                }
                if (!negated(text, idx)) {
                    return new Result(true, keyword, kind);
                }
                from = idx + keyword.length();
            }
        }
        return Result.none();
    }

    /**
     * 判断风险词之前是否存在否定表达，例如"我没有自杀的想法"
     */
    private boolean negated(String text, int index) {
        int start = Math.max(0, index - NEGATION_WINDOW);
        String window = text.substring(start, index);
        return NEGATIONS.stream().anyMatch(window::contains);
    }

    /**
     * 命中风险时的固定回复话术。
     * 不交给大模型生成，避免措辞不稳定或给出不当建议。
     */
    public String crisisReply(Result risk, boolean hasConsultant) {
        String reply = risk.kind() == Kind.EYE_EMERGENCY ? eyeReply() : selfHarmReply();
        StringBuilder sb = new StringBuilder(reply);
        sb.append("\n\n");
        if (hasConsultant) {
            sb.append("我已经把这次对话标记为需要人工跟进，你的随访顾问会尽快联系你。");
        } else {
            sb.append("你也可以在「我的随访」里联系随访顾问，或者在对话框里点「转人工」。");
        }
        return sb.toString();
    }

    /**
     * 眼部急症话术：先明确"该去哪儿"，再给路上要避免的动作
     */
    private String eyeReply() {
        return "你说的这个情况，可能属于需要尽快处理的眼科急症，不建议在家继续观察。\n\n"
                + "现在请这样做：\n"
                + "1. 尽快到就近医院的眼科急诊（有 24 小时眼科的医院优先），不要等到下次门诊。\n"
                + "2. 化学液体进眼：立刻用大量清水持续冲洗 15 分钟以上，边冲边去医院，不要揉眼。\n"
                + "3. 眼外伤或异物：不要按压眼球，不要自己尝试取出，用干净纱布轻盖后就医。\n"
                + "4. 突然视力下降、眼前黑影突然增多或闪光：避免剧烈运动、提重物、低头用力，尽快就医。\n"
                + "5. 术后出现伤口渗液、流脓、剧痛或视力明显下降：直接联系手术医院，不要自行滴药。\n\n"
                + "就医时把这几点告诉医生：什么时候开始的、单眼还是双眼、有没有外伤、最近有没有用药。";
    }

    /**
     * 自伤话术：保持原口径，不删减
     */
    private String selfHarmReply() {
        return "看到你刚才说的话，我很在意你的安全。\n\n"
                + "如果此刻你有伤害自己的想法，请先不要独自待着，把危险物品放到够不到的地方，"
                + "并马上联系一个你信任的人陪在身边。\n\n"
                + "可以立刻拨打：\n"
                + "· 全国 24 小时心理援助热线：12356\n"
                + "· 急救电话：120\n";
    }

    /**
     * 给前端/日志用的风险词表（脱敏展示，仅用于说明）
     */
    public Map<String, Integer> keywordStats() {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put("eyePhraseCount", EYE_PHRASES.size());
        map.put("eyePartCount", EYE_PARTS.size());
        map.put("eyeEventCount", EYE_EVENTS.size());
        map.put("chemicalCount", CHEMICALS.size());
        map.put("selfHarmCount", SELF_HARM.size());
        map.put("impliedRiskCount", IMPLIED_RISK.size());
        map.put("negationCount", NEGATIONS.size());
        return map;
    }
}
