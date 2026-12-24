package backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 预警记录返回（含规则、证据、干预建议、处置后依从性变化）
 */
@Data
public class AlertRecordVO {
    private Long id;
    private Integer alertType;
    private String ruleCode;
    private String ruleName;
    private Long patientId;
    private String patientName;
    private Long consultantId;
    private String consultantName;
    private String alertContent;
    /** 证据快照（JSON 解析后的结构：风险因子贡献 / 打卡窗口等） */
    private Map<String, Object> evidence;
    private Integer alertLevel;
    private Integer riskScore;
    private Integer handleStatus;
    private Long handleUserId;
    private String handleUserName;
    private LocalDateTime handleTime;
    private String handleRemark;
    private String handleResult;
    private String handleResultName;
    /** RAG 个性化干预建议 */
    private AlertInterventionVO intervention;
    /** 处置后 7 天依从性均值（不足 3 天无数据时不返回） */
    private Integer afterCompliance;
    /** 处置后较处置前的依从性变化 */
    private Integer complianceDelta;
    private LocalDateTime createTime;
}
