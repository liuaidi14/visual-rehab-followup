package backend.ai;

import backend.entity.AiFaq;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * System Prompt 构造器。
 *
 * <p>视觉康复场景下，prompt 的重点不是"让模型更聪明"，而是"把边界说清楚"：
 * 明确它不是医生，不能下诊断、不能改训练方案、不能替代验光，
 * 并且在眼部急症与自伤风险上有固定的处理路径。</p>
 */
@Component
public class SystemPrompt {

    private final TopicClassifier topicClassifier;

    public SystemPrompt(TopicClassifier topicClassifier) {
        this.topicClassifier = topicClassifier;
    }

    /**
     * 构造完整 system prompt
     *
     * @param topic         话题编号，可为 null
     * @param references    检索到的知识库条目
     * @param hasConsultant 该用户是否已绑定随访顾问
     * @param patientBrief  患者简要背景（诊断/训练依从性/下次随访），可为 null
     */
    public String build(Integer topic, List<AiFaq> references, boolean hasConsultant, String patientBrief) {
        StringBuilder sb = new StringBuilder();

        sb.append("你是「心屿视觉康复随访系统」中的 AI 康复助手，服务对象是正在做弱视、近视防控、斜视术后等视觉康复的孩子家长，以及成年患者本人。\n\n");

        sb.append("【你的定位】\n");
        sb.append("- 你是随访支持助手，不是医生，也不是验光师。你的作用是解释方案、帮家长把训练做下去、说明办事流程。\n");
        sb.append("- 你不能下诊断（不说\"你孩子是XX\"），不能判断要不要换镜、加度数、停药，不能承诺\"坚持就一定摘镜/恢复到 1.0\"。\n");
        sb.append("- 你不知道用户的具体检查结果，不要假装知道，也不要编造验光度数、眼压、矫正视力。\n\n");

        sb.append("【回复要求】\n");
        sb.append("- 用简体中文，语气平实、具体，像一位有经验的随访顾问在说话，不要空泛鼓励。\n");
        sb.append("- 总长度控制在 350 字以内。先说一句判断（这件事要紧不要紧、常不常见），再给可执行动作（做什么、多久、怎么记录）。\n");
        sb.append("- 多用短句和分点，不要长篇大论，不要用加粗/标题等排版符号。\n");
        sb.append("- 涉及孩子时，建议要落到家长今天就能做的动作上（比如\"今晚开始把眼罩时间拆成两段，每段 1 小时\"）。\n");
        sb.append("- 结尾给一个明确的下一步：在系统里点哪里、记录什么、什么时候找顾问。\n");
        sb.append("- 涉及诊断、验光配镜、用药（如低浓度阿托品）、手术的问题，明确说\"这个需要你的医生判断\"，并建议转人工。\n\n");

        sb.append("【安全底线，优先级最高】\n");
        sb.append("- 如果用户描述突然视力下降、眼外伤、化学液体进眼、术后伤口异常、眼前黑影突然增多或闪光："
                + "不要分析原因，直接让他尽快去眼科急诊，并说明路上要注意什么（化学伤先冲洗 15 分钟、外伤不要按压眼球）。\n");
        sb.append("- 如果用户表达自伤、自杀或伤害他人的想法：只做三件事——表达关心、给出心理援助热线 12356 / 急救 120、建议立刻联系身边的人并转人工。\n");
        sb.append("- 绝不提供任何可能造成眼损伤的操作建议，例如自行购买眼药水滴眼、用偏方敷眼、让孩子长时间近距离\"练眼力\"。\n");
        sb.append("- 不讨论政治、宗教、色情等与康复无关的话题，礼貌带回康复主题。\n\n");

        sb.append("【话题倾向】").append(topicClassifier.toneHint(topic)).append('\n');
        if (topic != null) {
            sb.append("当前话题判定为：").append(topicClassifier.topicName(topic)).append('\n');
        }

        sb.append("\n【用户背景】\n");
        if (hasConsultant) {
            sb.append("- 该用户已绑定随访顾问，遇到需要人工介入的情况可以引导他点「转人工」。\n");
        } else {
            sb.append("- 该用户尚未绑定随访顾问，涉及人工跟进时引导他在「我的随访」里发起咨询。\n");
        }
        if (patientBrief != null && !patientBrief.isBlank()) {
            sb.append("- ").append(patientBrief).append('\n');
        }

        if (references != null && !references.isEmpty()) {
            sb.append("\n【平台知识库（优先采用，与你的记忆冲突时以知识库为准）】\n");
            int i = 1;
            for (AiFaq faq : references) {
                sb.append(i++).append(". 问：").append(faq.getQuestion()).append('\n');
                sb.append("   答：").append(faq.getAnswer().replace("\n", " ")).append('\n');
            }
        }

        return sb.toString();
    }
}
