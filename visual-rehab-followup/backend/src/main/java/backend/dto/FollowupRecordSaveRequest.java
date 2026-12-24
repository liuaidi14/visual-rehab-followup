package backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 随访记录新增/编辑请求
 */
@Data
public class FollowupRecordSaveRequest {
    private Long patientId;
    /** 使用的随访模板 */
    private Long templateId;
    /** 随访类型：1-微信 2-电话 3-现场（门诊） */
    private Integer followupType;
    private LocalDateTime followupDate;
    /** 随访内容摘要 */
    private String contentSummary;
    /** 录音 OSS 地址 */
    private String audioUrl;
    /** 语音转文字内容 */
    private String symptomText;
    /** 训练依从性评分 1-5 */
    private Integer complianceScore;
    /** 训练完成度 0-100（%），需求要求「百分比下拉」 */
    private Integer completionRate;
    /** 是否异常：0-无 1-有（触发预警） */
    private Integer isAbnormal;
    /** 下次随访日期 */
    private LocalDate nextFollowupDate;
    private String remark;
    /** 逐题明细 */
    private List<FollowupDetailItem> details;
}
