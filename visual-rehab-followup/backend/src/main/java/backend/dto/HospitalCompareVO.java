package backend.dto;

import lombok.Data;

/**
 * 医院/区域对比
 */
@Data
public class HospitalCompareVO {
    private Long hospitalId;
    private String hospitalName;
    /** 患者数 */
    private Long patientCount;
    /** 随访次数 */
    private Long followupCount;
    /** 流失预警患者数 */
    private Long warningCount;
}
