package backend.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 排班查询条件
 */
@Data
public class ScheduleQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    private Long userId;
    private Long hospitalId;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
    private Integer shiftType;
}
