package backend.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 随访记录查询条件
 */
@Data
public class FollowupRecordQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    private Long patientId;
    /** 患者姓名模糊搜索 */
    private String keyword;
    /** 随访类型：1-微信 2-电话 3-现场 */
    private Integer followupType;
    /** 起始日期 */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    /** 结束日期 */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
    /** 是否异常 */
    private Integer isAbnormal;
    /** 顾问（管理员可筛） */
    private Long consultantId;
    /** 医生（管理员可筛） */
    private Long doctorId;
}
