package backend.service;

import backend.dto.AlertQueryRequest;
import backend.dto.AlertRecordVO;
import backend.dto.PageResult;
import backend.entity.AlertRecord;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.Map;

public interface AlertService extends IService<AlertRecord> {

    /** 分页查询预警（按角色隔离） */
    PageResult<AlertRecordVO> pageQuery(AlertQueryRequest request);

    /** 处理预警 */
    void handle(Long id, String handleRemark);

    /** 未处理预警数量（小红点） */
    Long unhandledCount();

    /** 全量扫描（定时任务/手动触发），返回各类型生成数量 */
    Map<String, Object> scanAll();

    /** 扫描超期未随访患者，生成流失预警 */
    int scanLostPatients();

    /** 扫描连续3天集中建档，生成空档预警 */
    int scanConcentratedGap();

    /** 扫描连续3天集中结案（≥5人/天），生成飞单嫌疑预警 */
    int scanConcentratedClose();
}
