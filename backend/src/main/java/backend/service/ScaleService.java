package backend.service;

import backend.dto.PageResult;
import backend.dto.ScaleRecordSaveRequest;
import backend.dto.ScaleRecordVO;
import backend.dto.ScaleSaveRequest;
import backend.dto.ScaleTrendPointVO;
import backend.dto.ScaleVO;
import backend.entity.Scale;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

public interface ScaleService extends IService<Scale> {

    List<ScaleVO> listScales(Integer scaleType, Boolean onlyEnabled);

    Long createScale(ScaleSaveRequest request);

    void updateScale(Long id, ScaleSaveRequest request);

    void deleteScale(Long id);

    /** 提交评测（自动求和 + 分级） */
    Long submitRecord(ScaleRecordSaveRequest request);

    PageResult<ScaleRecordVO> pageRecords(Long patientId, Long scaleId, Integer pageNum, Integer pageSize);

    ScaleRecordVO getRecordDetail(Long id);

    /** 患者某量表分数趋势 */
    List<ScaleTrendPointVO> trend(Long patientId, Long scaleId);
}
