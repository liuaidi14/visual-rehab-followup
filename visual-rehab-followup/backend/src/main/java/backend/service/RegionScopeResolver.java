package backend.service;

import backend.common.UserContext;
import backend.entity.Hospital;
import backend.entity.Patient;
import backend.entity.User;
import backend.mapper.HospitalMapper;
import backend.mapper.PatientMapper;
import backend.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 区域数据范围解析器（区域经理专用）。
 *
 * <p>口径（与业务方确认）：
 * <ul>
 *   <li>区域编码用 GB/T 2260 行政区划码前缀，<b>长度即层级</b>：2 位=省、4 位=市、6 位=区县。
 *       例：{@code 11}=北京全市，{@code 1101}=北京市辖区，{@code 110101}=东城区。</li>
 *   <li>匹配方式为「截断前缀」而非补零码，一条 SQL 通吃三级：
 *       {@code LEFT(实体码, 管辖码长度) = 管辖码}。</li>
 *   <li>患者归属：<b>建档医院优先</b>（{@code patients.hospital_id -> hospitals.region_code}），
 *       医院为空时退到<b>责任顾问的区域</b>兜底；两者都没有的患者进「未分配」，
 *       区域经理一律看不到（不默认塞进任何区域，否则报表与飞单审计都会失真）。</li>
 *   <li>顾问归属直接取 {@code users.region_code}，不经过医院——顾问跨院服务是常态。</li>
 * </ul>
 */
@Component
public class RegionScopeResolver {

    /** 区域经理角色 */
    public static final int ROLE_REGION_MANAGER = 5;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private HospitalMapper hospitalMapper;

    @Autowired
    private PatientMapper patientMapper;

    /** 当前登录人是否为区域经理 */
    public boolean isRegionManager() {
        Integer role = UserContext.getRole();
        return role != null && role == ROLE_REGION_MANAGER;
    }

    /** 当前区域经理的管辖编码；非区域经理或未配置区域返回 null */
    public String currentRegionCode() {
        if (!isRegionManager()) {
            return null;
        }
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return null;
        }
        User user = userMapper.selectById(userId);
        if (user == null || !StringUtils.hasText(user.getRegionCode())) {
            return null;
        }
        return user.getRegionCode().trim();
    }

    /** 管辖范围内的医院 ID 集合（按 hospitals.region_code 前缀匹配） */
    public List<Long> hospitalIds() {
        String region = currentRegionCode();
        if (region == null) {
            return Collections.emptyList();
        }
        return hospitalMapper.selectList(new LambdaQueryWrapper<Hospital>()
                        .select(Hospital::getId)
                        .apply("LEFT(region_code, {0}) = {1}", region.length(), region))
                .stream().map(Hospital::getId).collect(Collectors.toList());
    }

    /** 管辖范围内的顾问 ID 集合（role=2 且 users.region_code 前缀匹配） */
    public List<Long> consultantIds() {
        String region = currentRegionCode();
        if (region == null) {
            return Collections.emptyList();
        }
        return userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getId)
                        .eq(User::getRole, 2)
                        .apply("LEFT(region_code, {0}) = {1}", region.length(), region))
                .stream().map(User::getId).collect(Collectors.toList());
    }

    /**
     * 管辖范围内的患者 ID 集合。
     * 直接复用 {@link #patientScopeSql()}，保证单点判断、列表查询、看板聚合三处口径完全一致。
     * 区域经理未配置区域时返回空集合（看不到任何数据，安全的默认）。
     */
    public List<Long> patientIds() {
        if (currentRegionCode() == null) {
            return Collections.emptyList();
        }
        return patientMapper.selectObjs(new QueryWrapper<Patient>()
                        .select("id")
                        .inSql("id", patientScopeSql()))
                .stream()
                .filter(Objects::nonNull)
                .map(o -> ((Number) o).longValue())
                .collect(Collectors.toList());
    }

    /**
     * 患者范围子查询 SQL，供随访/病历/量表/预警等表用 {@code inSql} 关联，
     * 避免把两万个 ID 拉进内存拼 IN。
     */
    public String patientScopeSql() {
        String region = currentRegionCode();
        if (region == null) {
            return "select id from patients where 1 = 0";
        }
        List<Long> hospitals = hospitalIds();
        List<Long> consultants = consultantIds();
        if (hospitals.isEmpty() && consultants.isEmpty()) {
            return "select id from patients where 1 = 0";
        }

        StringBuilder sql = new StringBuilder("select id from patients where deleted = 0 and (");
        if (!hospitals.isEmpty()) {
            sql.append("hospital_id in (").append(joinIds(hospitals)).append(")");
        }
        if (!consultants.isEmpty()) {
            if (!hospitals.isEmpty()) {
                sql.append(" or ");
            }
            // 医院为空的存量患者，退到责任顾问的区域，避免漏掉
            sql.append("(hospital_id is null and current_consultant_id in (")
                    .append(joinIds(consultants)).append("))");
        }
        return sql.append(")").toString();
    }

    /** 判断某个医院是否在管辖范围内（用于医院详情/对比的单点校验） */
    public boolean containsHospital(Long hospitalId) {
        return hospitalId != null && hospitalIds().contains(hospitalId);
    }

    /**
     * 单点校验：区域经理能否访问该患者。
     * 只查医院/顾问两张表，不拉全量患者 ID，适合详情页这类高频单条判断。
     */
    public boolean canAccess(Patient patient) {
        if (patient == null) {
            return false;
        }
        String region = currentRegionCode();
        if (region == null) {
            return false;
        }
        if (patient.getHospitalId() != null) {
            return containsHospital(patient.getHospitalId());
        }
        // 医院为空时退到责任顾问的区域
        return patient.getCurrentConsultantId() != null
                && consultantIds().contains(patient.getCurrentConsultantId());
    }

    private String joinIds(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
}
