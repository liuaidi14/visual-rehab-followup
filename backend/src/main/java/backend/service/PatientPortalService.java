package backend.service;

import backend.dto.PageResult;
import backend.dto.PortalCheckinRequest;
import backend.dto.PortalFollowupVO;
import backend.dto.PortalOverviewVO;
import backend.dto.PortalPlanVO;
import backend.dto.ScaleRecordVO;
import backend.dto.ScaleVO;

import java.util.List;

/**
 * 患者自助端
 * 所有方法的患者身份都从登录态反查（users.id -> patients.user_id），
 * 不接受任何前端传入的 patientId，避免越权看别人档案。
 */
public interface PatientPortalService {

    PortalOverviewVO overview();

    PageResult<PortalFollowupVO> myFollowups(Integer pageNum, Integer pageSize);

    List<PortalPlanVO> myPlans();

    List<ScaleVO> availableScales();

    PageResult<ScaleRecordVO> myScaleRecords(Integer pageNum, Integer pageSize);

    /** 提交自评，返回记录 ID */
    Long submitScale(Long scaleId, List<Integer> answerScores);

    /** 每日训练打卡，训练或遮盖没做到时给责任顾问落一条预警 */
    String checkin(PortalCheckinRequest request);
}
