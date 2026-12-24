package backend.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 操作日志查询条件（防飞单审计）
 */
@Data
public class OperationLogQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 20;
    /** 模块：patient / followup / export / user ... */
    private String module;
    /** 操作类型，如 view_full_phone / export / patient_close */
    private String operationType;
    /** 操作人姓名或工号 */
    private String keyword;
    private Long userId;
    private LocalDate startDate;
    private LocalDate endDate;
}
