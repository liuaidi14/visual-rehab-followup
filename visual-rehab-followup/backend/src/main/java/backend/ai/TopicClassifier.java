package backend.ai;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 话题分类器（规则版）。
 *
 * <p>按视觉康复场景把对话分四类：训练方案 / 用眼生活 / 心理与家庭 / 事务办理，
 * 用于后台统计、知识库命中加分与回复语气调整。这里用关键词打分而不是让大模型分类：</p>
 * <ol>
 *   <li>零成本、零延迟，不消耗 token；</li>
 *   <li>结果稳定，便于做统计口径；</li>
 *   <li>没有 Key 的降级模式下也能正常工作。</li>
 * </ol>
 *
 * <p>编号与 {@code ai_faqs.category} 一致（1 训练 / 2 用眼生活 / 3 心理 / 4 事务），
 * 改编号要同步改库里的历史数据。</p>
 */
@Component
public class TopicClassifier {

    /** 训练方案：遮盖、训练项目、训练时长与依从性 */
    public static final int TOPIC_TRAINING = 1;
    /** 用眼生活：户外、电子屏、读写姿势、照明、饮食 */
    public static final int TOPIC_LIFE = 2;
    /** 心理与家庭：孩子抗拒、家长焦虑、被同学议论 */
    public static final int TOPIC_PSYCH = 3;
    /** 事务办理：复查预约、配镜、资料上传、报销与证明 */
    public static final int TOPIC_AFFAIR = 4;

    private static final Map<Integer, List<String>> KEYWORDS = new LinkedHashMap<>();

    static {
        // 顺序即同分时的优先级：训练 > 心理 > 事务 > 用眼生活
        KEYWORDS.put(TOPIC_TRAINING, List.of(
                "遮盖", "眼罩", "遮眼睛", "遮住", "盖住好眼", "串珠", "穿针", "描红", "插板",
                "红闪", "光栅", "精细训练", "视觉训练", "弱视训练", "训练", "练眼", "打卡",
                "依从", "不肯戴", "不愿戴", "不愿意戴", "偷偷摘", "摘掉眼罩", "戴不住",
                "坐不住", "不配合", "训练时长", "每天多久", "一天几次", "训练方案", "加量",
                "视力提升", "矫正视力", "提升慢", "没效果", "没进步", "戴镜"
        ));
        KEYWORDS.put(TOPIC_PSYCH, List.of(
                "情绪", "焦虑", "着急", "担心", "心疼", "自责", "内疚", "崩溃", "哭", "压力",
                "抗拒", "抵触", "闹", "发脾气", "哄不住", "奖励", "被嘲笑", "嘲笑", "同学",
                "自卑", "不想去幼儿园", "不想上学", "家里人", "家人", "老人", "爷爷奶奶",
                "不理解", "吵架", "分歧", "夫妻", "亲子", "管不了"
        ));
        KEYWORDS.put(TOPIC_AFFAIR, List.of(
                "预约", "复诊", "复查", "挂号", "病历", "资料", "上传", "报告", "验光单",
                "配镜", "眼镜", "换镜", "阿托品", "报销", "费用", "多少钱", "医保", "证明",
                "请假", "办理", "流程", "随访", "记录", "建档", "转院", "顾问", "怎么弄",
                "密码", "登录", "账号", "预警"
        ));
        KEYWORDS.put(TOPIC_LIFE, List.of(
                "户外", "晒太阳", "电子产品", "手机", "电视", "平板", "看动画", "屏幕", "用眼",
                "读写", "姿势", "距离", "照明", "灯光", "台灯", "护眼灯", "看书", "作业",
                "饮食", "吃", "叶黄素", "维生素", "胡萝卜", "睡觉", "作息", "运动", "游泳",
                "跳舞", "上课", "幼儿园", "近视", "度数", "涨", "加深", "多少度", "散光"
        ));
    }

    /**
     * 分类：命中关键词最多的话题胜出；同分时按声明顺序（训练 &gt; 心理 &gt; 事务 &gt; 用眼生活）
     *
     * @return 话题编号；完全无法判断时返回 null
     */
    public Integer classify(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        Integer best = null;
        int bestScore = 0;
        for (Map.Entry<Integer, List<String>> entry : KEYWORDS.entrySet()) {
            int score = 0;
            for (String keyword : entry.getValue()) {
                int from = 0;
                while (true) {
                    int idx = text.indexOf(keyword, from);
                    if (idx < 0) {
                        break;
                    }
                    score++;
                    from = idx + keyword.length();
                }
            }
            // 严格大于，保证同分时保留先遍历到的更高优先级话题
            if (score > bestScore) {
                bestScore = score;
                best = entry.getKey();
            }
        }
        return bestScore > 0 ? best : null;
    }

    /**
     * 话题名称，用于前端展示、知识库分类与导出
     */
    public String topicName(Integer topic) {
        if (topic == null) {
            return "未分类";
        }
        return switch (topic) {
            case TOPIC_TRAINING -> "训练方案";
            case TOPIC_LIFE -> "用眼生活";
            case TOPIC_PSYCH -> "心理与家庭";
            case TOPIC_AFFAIR -> "事务办理";
            default -> "未分类";
        };
    }

    /**
     * 给大模型的语气倾向提示：不同话题的回复侧重不同
     */
    public String toneHint(Integer topic) {
        if (topic == null) {
            return "先确认孩子年龄和诊断，再给可执行的建议。";
        }
        return switch (topic) {
            case TOPIC_TRAINING -> "用户关心训练方案与坚持度。给具体做法（时长、频次、怎么让孩子配合），不要承诺视力一定提升多少。";
            case TOPIC_LIFE -> "用户关心日常用眼习惯。给可量化的行为标准（距离、时长、户外小时数），少讲原理。";
            case TOPIC_PSYCH -> "用户在有情绪或家庭分歧。先承接情绪、肯定他的付出，再给一两句能立刻用上的沟通话术。";
            case TOPIC_AFFAIR -> "用户在问办事流程。直接给步骤、所需材料、去哪儿办、找谁，尽量清单化。";
            default -> "先确认孩子年龄和诊断，再给可执行的建议。";
        };
    }
}
