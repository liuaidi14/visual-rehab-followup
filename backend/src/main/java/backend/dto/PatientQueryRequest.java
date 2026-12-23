package backend.dto;

import lombok.Data;

/**
 * 患者列表查询条件
 */
@Data
public class PatientQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    /** 关键词：姓名 / 手机号 / 病历号 模糊匹配 */
    private String keyword;
    /** 随访状态：1-待随访 2-随访中 3-已随访 4-流失预警 5-已流失 */
    private Integer followupStatus;
    /** 主诊断（模糊） */
    private String disease;
    /** 患者来源 */
    private String source;
    /** 归属状态：1-公司 2-医生 3-顾问 */
    private Integer belongStatus;
    /** 医院（管理员可按医院筛） */
    private Long hospitalId;
    /** 责任顾问 */
    private Long consultantId;
    /** 责任医生 */
    private Long doctorId;
}
