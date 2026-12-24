package backend.service;

import backend.dto.ConsultantRankVO;
import backend.dto.DashboardOverviewVO;
import backend.dto.HospitalCompareVO;
import backend.dto.NameValueVO;
import backend.dto.TrendPointVO;

import java.util.List;

public interface DashboardService {

    /** 总览卡片 */
    DashboardOverviewVO overview();

    /** 病种分布 */
    List<NameValueVO> diseaseDistribution();

    /** 随访方式分布 */
    List<NameValueVO> followupTypeDistribution();

    /** 随访趋势（近 N 天，缺省补 0） */
    List<TrendPointVO> followupTrend(int days);

    /** 新增患者趋势（近 N 天，缺省补 0） */
    List<TrendPointVO> patientTrend(int days);

    /** 顾问工作量排名 */
    List<ConsultantRankVO> consultantRank(int limit);

    /** 医院/区域对比 */
    List<HospitalCompareVO> hospitalComparison();
}
