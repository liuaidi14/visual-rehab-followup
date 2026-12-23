package backend.dto;

import lombok.Data;

import java.util.List;

/**
 * 通用分页返回结构
 */
@Data
public class PageResult<T> {
    /** 当前页码 */
    private Integer pageNum;
    /** 每页条数 */
    private Integer pageSize;
    /** 总记录数 */
    private Long total;
    /** 总页数 */
    private Integer pages;
    /** 数据列表 */
    private List<T> list;

    public static <T> PageResult<T> of(Integer pageNum, Integer pageSize, Long total, List<T> list) {
        PageResult<T> result = new PageResult<>();
        result.setPageNum(pageNum);
        result.setPageSize(pageSize);
        result.setTotal(total);
        result.setPages(pageSize == null || pageSize == 0 ? 0 : (int) ((total + pageSize - 1) / pageSize));
        result.setList(list);
        return result;
    }
}
