package backend.mapper;

import backend.dto.ConsultantRankVO;
import backend.dto.HospitalCompareVO;
import backend.dto.NameValueVO;
import backend.dto.TrendPointVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理端/区域端看板聚合查询。
 *
 * <p>每个方法都带一个 {@code scope} 参数：患者范围子查询 SQL。
 * 管理员传全量、区域经理传本区域（由 RegionScopeResolver 生成），
 * 这样同一套看板不用写两遍，也不会出现两套口径漂移。
 *
 * <p>{@code ${scope}} 为字符串拼接，内容仅由后端生成（只含数字 ID 或固定条件），
 * 不接受任何外部输入，无注入风险。
 */
@Mapper
public interface DashboardMapper {

    /** 病种分布 TOP 10 */
    @Select("SELECT IFNULL(primary_disease, '未填写') AS name, COUNT(*) AS value " +
            "FROM patients WHERE deleted = 0 AND id IN (${scope}) " +
            "GROUP BY IFNULL(primary_disease, '未填写') " +
            "ORDER BY value DESC LIMIT 10")
    List<NameValueVO> selectDiseaseDistribution(@Param("scope") String scope);

    /** 随访方式分布 */
    @Select("SELECT CASE followup_type WHEN 1 THEN '微信' WHEN 2 THEN '电话' WHEN 3 THEN '现场' ELSE '其他' END AS name, " +
            "COUNT(*) AS value FROM followup_records WHERE deleted = 0 AND patient_id IN (${scope}) " +
            "GROUP BY followup_type ORDER BY value DESC")
    List<NameValueVO> selectFollowupTypeDistribution(@Param("scope") String scope);

    /** 随访趋势（按天） */
    @Select("SELECT DATE_FORMAT(followup_date, '%Y-%m-%d') AS date, COUNT(*) AS `count` " +
            "FROM followup_records WHERE deleted = 0 AND followup_date >= #{start} " +
            "AND patient_id IN (${scope}) " +
            "GROUP BY DATE_FORMAT(followup_date, '%Y-%m-%d') ORDER BY date")
    List<TrendPointVO> selectFollowupTrend(@Param("scope") String scope,
                                           @Param("start") LocalDateTime start);

    /** 新增患者趋势（按天） */
    @Select("SELECT DATE_FORMAT(create_time, '%Y-%m-%d') AS date, COUNT(*) AS `count` " +
            "FROM patients WHERE deleted = 0 AND create_time >= #{start} AND id IN (${scope}) " +
            "GROUP BY DATE_FORMAT(create_time, '%Y-%m-%d') ORDER BY date")
    List<TrendPointVO> selectPatientTrend(@Param("scope") String scope,
                                          @Param("start") LocalDateTime start);

    /**
     * 顾问工作量排名。
     * 只列「本范围内确实在管患者」的顾问，区域经理因此天然只看到自己片区的顾问。
     */
    @Select("SELECT u.id AS consultant_id, IFNULL(NULLIF(u.real_name, ''), u.username) AS consultant_name, " +
            "(SELECT COUNT(*) FROM patients p WHERE p.deleted = 0 AND p.current_consultant_id = u.id " +
            "  AND p.id IN (${scope})) AS patient_count, " +
            "(SELECT COUNT(*) FROM followup_records r WHERE r.deleted = 0 AND r.consultant_id = u.id " +
            "  AND r.patient_id IN (${scope})) AS total_followups, " +
            "(SELECT COUNT(*) FROM followup_records r WHERE r.deleted = 0 AND r.consultant_id = u.id " +
            "  AND r.followup_date >= #{monthStart} AND r.patient_id IN (${scope})) AS month_followups " +
            "FROM users u WHERE u.deleted = 0 AND u.role = 2 AND u.account_status = 1 " +
            "AND EXISTS (SELECT 1 FROM patients p2 WHERE p2.deleted = 0 " +
            "  AND p2.current_consultant_id = u.id AND p2.id IN (${scope})) " +
            "ORDER BY total_followups DESC, patient_count DESC LIMIT #{limit}")
    List<ConsultantRankVO> selectConsultantRank(@Param("scope") String scope,
                                                @Param("monthStart") LocalDateTime monthStart,
                                                @Param("limit") int limit);

    /**
     * 医院/区域对比。
     * {@code hospitalFilter} 为医院范围子查询，区域经理只看自己片区的医院。
     */
    @Select("SELECT h.id AS hospital_id, h.hospital_name, " +
            "(SELECT COUNT(*) FROM patients p WHERE p.deleted = 0 AND p.hospital_id = h.id) AS patient_count, " +
            "(SELECT COUNT(*) FROM followup_records r WHERE r.deleted = 0 AND r.hospital_id = h.id) AS followup_count, " +
            "(SELECT COUNT(*) FROM patients p WHERE p.deleted = 0 AND p.hospital_id = h.id AND (p.status = 1 OR p.followup_status = 4)) AS warning_count " +
            "FROM hospitals h WHERE h.deleted = 0 AND h.id IN (${hospitalFilter}) " +
            "ORDER BY patient_count DESC")
    List<HospitalCompareVO> selectHospitalComparison(@Param("hospitalFilter") String hospitalFilter);

    /** 活跃顾问数（区间内有随访记录） */
    @Select("SELECT COUNT(DISTINCT consultant_id) FROM followup_records " +
            "WHERE deleted = 0 AND followup_date >= #{start} AND patient_id IN (${scope})")
    Long selectActiveConsultants(@Param("scope") String scope,
                                 @Param("start") LocalDateTime start);
}
