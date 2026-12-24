package backend.dto;

import lombok.Data;

/**
 * 通用「名称-数值」统计项（饼图/柱状图）
 */
@Data
public class NameValueVO {
    private String name;
    private Long value;

    public NameValueVO() {
    }

    public NameValueVO(String name, Long value) {
        this.name = name;
        this.value = value;
    }
}
