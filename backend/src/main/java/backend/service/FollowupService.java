package backend.service;

import backend.dto.FollowupRecordQueryRequest;
import backend.dto.FollowupRecordSaveRequest;
import backend.dto.FollowupRecordVO;
import backend.dto.FollowupStatisticsVO;
import backend.dto.PageResult;
import backend.entity.FollowupRecord;
import com.baomidou.mybatisplus.extension.service.IService;

public interface FollowupService extends IService<FollowupRecord> {

    /** 分页查询随访记录（按角色数据隔离） */
    PageResult<FollowupRecordVO> pageQuery(FollowupRecordQueryRequest request);

    /** 随访记录详情（含逐题明细） */
    FollowupRecordVO getDetail(Long id);

    /** 新增随访记录（联动患者状态/计划/预警） */
    Long create(FollowupRecordSaveRequest request);

    /** 编辑随访记录 */
    void update(Long id, FollowupRecordSaveRequest request);

    /** 删除随访记录 */
    void delete(Long id);

    /** 首页统计 */
    FollowupStatisticsVO statistics();
}
