package backend.dto;

import lombok.Data;

/**
 * 量表分数趋势点
 */
@Data
public class ScaleTrendPointVO {
    /** 评估日期 yyyy-MM-dd */
    private String date;
    private Double score;
    private String level;
}
