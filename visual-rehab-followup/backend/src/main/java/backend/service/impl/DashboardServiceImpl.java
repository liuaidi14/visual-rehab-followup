package backend.service.impl;

import backend.common.UserContext;
import backend.dto.ConsultantRankVO;
import backend.dto.DashboardOverviewVO;
import backend.dto.HospitalCompareVO;
import backend.dto.NameValueVO;
import backend.dto.TrendPointVO;
import backend.entity.AlertRecord;
import backend.entity.FollowupPlan;
import backend.entity.FollowupRecord;
import backend.entity.MedicalRecord;
import backend.entity.Patient;
import backend.mapper.AlertRecordMapper;
import backend.mapper.DashboardMapper;
import backend.mapper.FollowupPlanMapper;
import backend.mapper.FollowupRecordMapper;
import backend.mapper.MedicalRecordMapper;
import backend.mapper.PatientMapper;
import backend.service.DashboardService;
import backend.service.RegionScopeResolver;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 管理端 / 区域端共用看板。
 *
 * <p>数据范围由 {@link #patientScope()} 与 {@link #hospitalScope()} 决定：
 * 管理员看到全量，区域经理只看到本区域（医院优先 + 顾问兜底），
 * 其余角色一律为空。前端同一个页面，登录角色不同看到的数字不同。
 */
@Service
public class DashboardServiceImpl implements DashboardService {

    private static final int ROLE_ADMIN = 4;

    @Autowired
    private DashboardMapper dashboardMapper;

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private FollowupRecordMapper followupRecordMapper;

    @Autowired
    private MedicalRecordMapper medicalRecordMapper;

    @Autowired
    private AlertRecordMapper alertRecordMapper;

    @Autowired
    private FollowupPlanMapper followupPlanMapper;

    @Autowired
    private RegionScopeResolver regionScopeResolver;

    @Override
    public DashboardOverviewVO overview() {
        LocalDate today = LocalDate.now();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        String scope = patientScope();

        DashboardOverviewVO vo = new DashboardOverviewVO();

        vo.setTotalPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)));
        vo.setTodayNewPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)
                .ge(Patient::getCreateTime, todayStart)));
        vo.setMonthNewPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)
                .ge(Patient::getCreateTime, monthStart)));
        vo.setPendingPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)
                .in(Patient::getFollowupStatus, 1, 2)));
        vo.setWarningPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)
                .and(w -> w.eq(Patient::getStatus, 1).or().eq(Patient::getFollowupStatus, 4))));

        vo.setTodayFollowups(followupRecordMapper.selectCount(new LambdaQueryWrapper<FollowupRecord>()
                .inSql(FollowupRecord::getPatientId, scope)
                .ge(FollowupRecord::getFollowupDate, todayStart)));
        vo.setMonthFollowups(followupRecordMapper.selectCount(new LambdaQueryWrapper<FollowupRecord>()
                .inSql(FollowupRecord::getPatientId, scope)
                .ge(FollowupRecord::getFollowupDate, monthStart)));

        vo.setUnhandledAlerts(countUnhandledAlerts(scope));
        vo.setTotalMedicalRecords(medicalRecordMapper.selectCount(new LambdaQueryWrapper<MedicalRecord>()
                .inSql(MedicalRecord::getPatientId, scope)));

        // 患者结构：在管 / 已结案 / 已流失
        vo.setOnTrackPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)
                .and(w -> w.isNull(Patient::getStatus).or().eq(Patient::getStatus, 0))));
        vo.setClosedPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)
                .eq(Patient::getStatus, 3)));
        vo.setLostPatients(patientMapper.selectCount(new LambdaQueryWrapper<Patient>()
                .inSql(Patient::getId, scope)
                .eq(Patient::getStatus, 2)));

        // 本月随访完成率 = 已完成计划 / 本月应随访计划
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        Long planTotal = followupPlanMapper.selectCount(new LambdaQueryWrapper<FollowupPlan>()
                .inSql(FollowupPlan::getPatientId, scope)
                .ge(FollowupPlan::getNextFollowupDate, today.withDayOfMonth(1))
                .le(FollowupPlan::getNextFollowupDate, monthEnd));
        Long planDone = followupPlanMapper.selectCount(new LambdaQueryWrapper<FollowupPlan>()
                .inSql(FollowupPlan::getPatientId, scope)
                .ge(FollowupPlan::getNextFollowupDate, today.withDayOfMonth(1))
                .le(FollowupPlan::getNextFollowupDate, monthEnd)
                .eq(FollowupPlan::getPlanStatus, 3));
        vo.setMonthPlanTotal(planTotal);
        vo.setMonthPlanDone(planDone);
        vo.setFollowupCompletionRate(planTotal == null || planTotal == 0 ? 0D
                : Math.round(planDone * 1000.0 / planTotal) / 10.0);

        // 本月平均训练完成度：直接反映康复训练执行质量
        List<FollowupRecord> monthRecords = followupRecordMapper.selectList(
                new LambdaQueryWrapper<FollowupRecord>()
                        .select(FollowupRecord::getCompletionRate)
                        .inSql(FollowupRecord::getPatientId, scope)
                        .ge(FollowupRecord::getFollowupDate, monthStart)
                        .isNotNull(FollowupRecord::getCompletionRate));
        double avg = monthRecords.stream().mapToInt(FollowupRecord::getCompletionRate).average().orElse(0);
        vo.setAvgCompletionRate(Math.round(avg * 10) / 10.0);

        Long active = dashboardMapper.selectActiveConsultants(scope, monthStart);
        vo.setActiveConsultants(active == null ? 0L : active);
        return vo;
    }

    @Override
    public List<NameValueVO> diseaseDistribution() {
        return dashboardMapper.selectDiseaseDistribution(patientScope());
    }

    @Override
    public List<NameValueVO> followupTypeDistribution() {
        return dashboardMapper.selectFollowupTypeDistribution(patientScope());
    }

    @Override
    public List<TrendPointVO> followupTrend(int days) {
        int d = normalizeDays(days);
        LocalDateTime start = LocalDate.now().minusDays(d - 1L).atStartOfDay();
        return fillMissingDays(dashboardMapper.selectFollowupTrend(patientScope(), start), d);
    }

    @Override
    public List<TrendPointVO> patientTrend(int days) {
        int d = normalizeDays(days);
        LocalDateTime start = LocalDate.now().minusDays(d - 1L).atStartOfDay();
        return fillMissingDays(dashboardMapper.selectPatientTrend(patientScope(), start), d);
    }

    @Override
    public List<ConsultantRankVO> consultantRank(int limit) {
        int size = limit <= 0 ? 10 : Math.min(limit, 50);
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        return dashboardMapper.selectConsultantRank(patientScope(), monthStart, size);
    }

    @Override
    public List<HospitalCompareVO> hospitalComparison() {
        return dashboardMapper.selectHospitalComparison(hospitalScope());
    }

    // ==================== 数据范围 ====================

    /**
     * 患者范围子查询。
     * 管理员全量；区域经理走 RegionScopeResolver（医院优先 + 顾问兜底）；其余为空。
     */
    private String patientScope() {
        Integer role = UserContext.getRole();
        if (role == null) {
            return "select id from patients where 1 = 0";
        }
        if (role == ROLE_ADMIN) {
            return "select id from patients where deleted = 0";
        }
        if (regionScopeResolver.isRegionManager()) {
            return regionScopeResolver.patientScopeSql();
        }
        return "select id from patients where 1 = 0";
    }

    /** 医院范围子查询，区域经理只看自己片区的医院 */
    private String hospitalScope() {
        if (!regionScopeResolver.isRegionManager()) {
            return "select id from hospitals where deleted = 0";
        }
        List<Long> ids = regionScopeResolver.hospitalIds();
        if (ids.isEmpty()) {
            return "select id from hospitals where 1 = 0";
        }
        return "select id from hospitals where id in ("
                + ids.stream().map(String::valueOf).collect(Collectors.joining(",")) + ")";
    }

    /**
     * 未处理预警数。
     * 区域经理除了本区域患者的预警，还要算上本区域顾问名下的预警——
     * 集中结案/流失这类预警没有 patient_id，只靠患者范围会漏掉，而它们正是飞单线索。
     */
    private Long countUnhandledAlerts(String scope) {
        LambdaQueryWrapper<AlertRecord> wrapper = new LambdaQueryWrapper<AlertRecord>()
                .eq(AlertRecord::getHandleStatus, 0);
        if (regionScopeResolver.isRegionManager()) {
            List<Long> consultantIds = regionScopeResolver.consultantIds();
            wrapper.and(w -> {
                w.inSql(AlertRecord::getPatientId, scope);
                if (!consultantIds.isEmpty()) {
                    w.or().in(AlertRecord::getConsultantId, consultantIds);
                }
            });
        }
        return alertRecordMapper.selectCount(wrapper);
    }

    // ==================== 私有方法 ====================

    private int normalizeDays(int days) {
        if (days <= 0) {
            return 7;
        }
        return Math.min(days, 90);
    }

    /**
     * 缺失日期补 0，保证前端折线图连续
     */
    private List<TrendPointVO> fillMissingDays(List<TrendPointVO> raw, int days) {
        Map<String, Long> map = new HashMap<>();
        if (raw != null) {
            for (TrendPointVO p : raw) {
                if (p.getDate() != null) {
                    map.put(p.getDate(), p.getCount() == null ? 0L : p.getCount());
                }
            }
        }
        List<TrendPointVO> result = new ArrayList<>(days);
        LocalDate today = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) {
            String date = today.minusDays(i).toString();
            TrendPointVO point = new TrendPointVO();
            point.setDate(date);
            point.setCount(map.getOrDefault(date, 0L));
            result.add(point);
        }
        return result;
    }
}
