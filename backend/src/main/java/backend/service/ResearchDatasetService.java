package backend.service;

import backend.dto.PageResult;
import backend.dto.ResearchApplyRequest;
import backend.dto.ResearchDatasetVO;
import backend.entity.ResearchDataset;
import com.baomidou.mybatisplus.extension.service.IService;

public interface ResearchDatasetService extends IService<ResearchDataset> {

    /** 提交导出申请 */
    Long apply(ResearchApplyRequest request);

    /** 分页查询：医生看自己的，管理员看全部 */
    PageResult<ResearchDatasetVO> pageQuery(Integer pageNum, Integer pageSize, Integer status);

    /** 审批（通过/驳回） */
    void approve(Long id, boolean pass, String remark);

    /** 生成 CSV 内容（仅已通过审批可下载） */
    String exportCsv(Long id);
}
