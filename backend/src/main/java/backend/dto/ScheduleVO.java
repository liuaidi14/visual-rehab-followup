package backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 排班返回
 */
@Data
public class ScheduleVO {
    private Long id;
    private Long userId;
    private String userName;
    private LocalDate scheduleDate;
    private Integer shiftType;
    private Long hospitalId;
    private String hospitalName;
    private Integer status;
    private String remark;
    private LocalDateTime createTime;
}
