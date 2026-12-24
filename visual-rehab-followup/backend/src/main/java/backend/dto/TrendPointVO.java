package backend.dto;

import lombok.Data;

/**
 * 趋势图数据点
 */
@Data
public class TrendPointVO {
    /** 日期 yyyy-MM-dd */
    private String date;
    private Long count;
}
