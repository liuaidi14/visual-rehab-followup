package backend.service;

import backend.dto.WorkbenchSummaryVO;
import backend.dto.WorkbenchTodoVO;

/**
 * 顾问/医生工作台
 */
public interface WorkbenchService {

    /**
     * 待办聚合
     *
     * @param type 可选过滤：ALERT / AI_TRANSFER / FOLLOWUP，为空返回全部
     */
    WorkbenchTodoVO todo(String type);

    /**
     * 首页数字概览
     */
    WorkbenchSummaryVO summary();
}
