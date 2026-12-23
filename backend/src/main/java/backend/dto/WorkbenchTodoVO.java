package backend.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 工作台待办聚合
 */
@Data
public class WorkbenchTodoVO {

    /** 各类待办条数：alertUnhandled / aiTransferPending / followupOverdue / followupToday / lostRisk */
    private Map<String, Long> counts;

    /** 合并后的待办流，按紧急程度 + 时间倒序 */
    private List<TodoItemVO> items;

    /** 待办总条数（未截断） */
    private Long total;
}
