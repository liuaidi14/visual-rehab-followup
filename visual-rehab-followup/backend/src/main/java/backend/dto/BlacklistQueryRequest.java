package backend.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 黑名单查询条件
 */
@Data
public class BlacklistQueryRequest {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    /** 值模糊搜索 */
    private String keyword;
    private Integer targetType;
    /** 1-生效 0-解除 */
    private Integer status;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
}
