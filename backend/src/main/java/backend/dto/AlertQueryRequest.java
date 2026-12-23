package backend.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 预警查询条件
 */
@Data
public class AlertQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    /** 1-流失预警 2-集中空档预警 3-异常指标 */
    private Integer alertType;
    /** 1-普通 2-重要 3-紧急 */
    private Integer alertLevel;
    /** 0-未处理 1-已处理 */
    private Integer handleStatus;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
}
