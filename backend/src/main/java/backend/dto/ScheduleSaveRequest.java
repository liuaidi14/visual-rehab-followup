package backend.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 排班新增/编辑
 */
@Data
public class ScheduleSaveRequest {
    private Long userId;
    private LocalDate scheduleDate;
    /** 1-早班 2-中班 3-晚班 4-全天 */
    private Integer shiftType;
    private Long hospitalId;
    private Integer status;
    private String remark;
}
