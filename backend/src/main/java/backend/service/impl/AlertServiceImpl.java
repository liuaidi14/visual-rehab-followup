package backend.service.impl;

import backend.common.UserContext;
import backend.dto.AlertQueryRequest;
import backend.dto.AlertRecordVO;
import backend.dto.PageResult;
import backend.entity.AlertRecord;
import backend.entity.Patient;
import backend.entity.User;
import backend.mapper.AlertRecordMapper;
import backend.mapper.PatientMapper;
import backend.service.RegionScopeResolver;
import backend.mapper.UserMapper;
import backend.service.AlertService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AlertServiceImpl extends ServiceImpl<AlertRecordMapper, AlertRecord> implements AlertService {

    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;
    private static final int ROLE_REGION_MANAGER = 5;

    /** 流失预警阈值：超过该天数未随访 */
    private static final int LOST_DAYS = 30;
    /** 集中建档阈值：连续 N 天 */
    private static final int GAP_DAYS = 3;
    /** 集中建档阈值：每日建档人数 */
    private static final int GAP_MIN_COUNT = 5;
    /** 集中结案阈值：连续 N 天 */
    private static final int CLOSE_DAYS = 3;
    /** 集中结案阈值：每日结案人数 */
    private static final int CLOSE_MIN_COUNT = 5;

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private backend.ws.WorkbenchPushService workbenchPushService;

    @Autowired
    private RegionScopeResolver regionScopeResolver;

    // ==================== 查询与处理 ====================

    @Override
    public PageResult<AlertRecordVO> pageQuery(AlertQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<AlertRecord> wrapper = new LambdaQueryWrapper<>();
        applyScope(wrapper);

        if (request.getAlertType() != null) {
            wrapper.eq(AlertRecord::getAlertType, request.getAlertType());
        }
        if (request.getAlertLevel() != null) {
            wrapper.eq(AlertRecord::getAlertLevel, request.getAlertLevel());
        }
        if (request.getHandleStatus() != null) {
            wrapper.eq(AlertRecord::getHandleStatus, request.getHandleStatus());
        }
        if (request.getStartDate() != null) {
            wrapper.ge(AlertRecord::getCreateTime, request.getStartDate().atStartOfDay());
        }
        if (request.getEndDate() != null) {
            wrapper.lt(AlertRecord::getCreateTime, request.getEndDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByAsc(AlertRecord::getHandleStatus)
                .orderByDesc(AlertRecord::getAlertLevel)
                .orderByDesc(AlertRecord::getCreateTime);

        PageHelper.startPage(pageNum, pageSize);
        List<AlertRecord> list = list(wrapper);
        PageInfo<AlertRecord> pageInfo = new PageInfo<>(list);

        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(list));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handle(Long id, String handleRemark) {
        AlertRecord alert = getById(id);
        if (alert == null) {
            throw new RuntimeException("预警记录不存在");
        }
        if (alert.getHandleStatus() != null && alert.getHandleStatus() == 1) {
            throw new RuntimeException("该预警已处理");
        }
        alert.setHandleStatus(1);
        alert.setHandleUserId(UserContext.getUserId());
        alert.setHandleTime(LocalDateTime.now());
        alert.setHandleRemark(handleRemark);
        updateById(alert);
    }

    @Override
    public Long unhandledCount() {
        LambdaQueryWrapper<AlertRecord> wrapper = new LambdaQueryWrapper<>();
        applyScope(wrapper);
        wrapper.eq(AlertRecord::getHandleStatus, 0);
        return count(wrapper);
    }

    // ==================== 扫描任务 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> scanAll() {
        int lostCount = scanLostPatients();
        int gapCount = scanConcentratedGap();
        int closeCount = scanConcentratedClose();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lostAlertCount", lostCount);
        result.put("gapAlertCount", gapCount);
        result.put("closeAlertCount", closeCount);
        result.put("scanTime", LocalDateTime.now().toString());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int scanLostPatients() {
        LocalDate threshold = LocalDate.now().minusDays(LOST_DAYS);

        // 候选：未流失、未结案的患者
        List<Patient> candidates = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                .in(Patient::getFollowupStatus, 1, 2, 3, 4)
                .and(w -> w.isNull(Patient::getStatus).or().in(Patient::getStatus, 0, 1)));

        if (candidates.isEmpty()) {
            return 0;
        }

        // 已存在未处理流失预警的患者，避免重复
        Set<Long> alertedPatientIds = alertRecordMapper()
                .selectList(new LambdaQueryWrapper<AlertRecord>()
                        .eq(AlertRecord::getAlertType, 1)
                        .eq(AlertRecord::getHandleStatus, 0))
                .stream().map(AlertRecord::getPatientId).filter(Objects::nonNull).collect(Collectors.toSet());

        int count = 0;
        for (Patient patient : candidates) {
            LocalDate baseDate = patient.getNextFollowupDate();
            if (baseDate == null && patient.getCreateTime() != null) {
                baseDate = patient.getCreateTime().toLocalDate();
            }
            if (baseDate == null || !baseDate.isBefore(threshold)) {
                continue;
            }
            if (alertedPatientIds.contains(patient.getId())) {
                continue;
            }

            long overdueDays = java.time.temporal.ChronoUnit.DAYS.between(baseDate, LocalDate.now());

            AlertRecord alert = new AlertRecord();
            alert.setAlertType(1);
            alert.setPatientId(patient.getId());
            alert.setConsultantId(patient.getCurrentConsultantId());
            alert.setAlertContent(String.format("患者【%s】已 %d 天未随访（应随访日期：%s），存在流失风险",
                    patient.getRealName() == null ? "未知" : patient.getRealName(), overdueDays, baseDate));
            alert.setAlertLevel(overdueDays >= 60 ? 3 : 2);
            alert.setHandleStatus(0);
            alert.setCreateTime(LocalDateTime.now());
            save(alert);

            // 实时推给责任顾问（等级 3 时同时推管理员）
            workbenchPushService.pushAlert(alert, patient.getRealName());

            // 联动患者状态：标记流失预警
            Patient upd = new Patient();
            upd.setId(patient.getId());
            upd.setStatus(1);
            upd.setFollowupStatus(4);
            upd.setUpdateTime(LocalDateTime.now());
            patientMapper.updateById(upd);

            alertedPatientIds.add(patient.getId());
            count++;
        }
        log.info("【流失预警】本轮生成 {} 条", count);
        return count;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int scanConcentratedGap() {
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(GAP_DAYS - 1L);

        List<Patient> recent = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                .select(Patient::getId, Patient::getCurrentConsultantId, Patient::getCreateTime)
                .isNotNull(Patient::getCurrentConsultantId)
                .ge(Patient::getCreateTime, start.atStartOfDay())
                .lt(Patient::getCreateTime, end.plusDays(1).atStartOfDay()));

        if (recent.isEmpty()) {
            return 0;
        }

        // 顾问 -> 日期 -> 建档数
        Map<Long, Map<LocalDate, Long>> agg = recent.stream()
                .filter(p -> p.getCreateTime() != null)
                .collect(Collectors.groupingBy(Patient::getCurrentConsultantId,
                        Collectors.groupingBy(p -> p.getCreateTime().toLocalDate(), Collectors.counting())));

        // 已存在未处理空档预警的顾问，避免重复
        Set<Long> alertedConsultants = alertRecordMapper()
                .selectList(new LambdaQueryWrapper<AlertRecord>()
                        .eq(AlertRecord::getAlertType, 2)
                        .eq(AlertRecord::getHandleStatus, 0))
                .stream().map(AlertRecord::getConsultantId).filter(Objects::nonNull).collect(Collectors.toSet());

        int count = 0;
        for (Map.Entry<Long, Map<LocalDate, Long>> entry : agg.entrySet()) {
            Long consultantId = entry.getKey();
            Map<LocalDate, Long> daily = entry.getValue();
            if (alertedConsultants.contains(consultantId)) {
                continue;
            }
            boolean continuous = true;
            for (int i = 0; i < GAP_DAYS; i++) {
                Long dailyCount = daily.getOrDefault(start.plusDays(i), 0L);
                if (dailyCount < GAP_MIN_COUNT) {
                    continuous = false;
                    break;
                }
            }
            if (!continuous) {
                continue;
            }

            String consultantName = getInChargeName(consultantId);
            AlertRecord alert = new AlertRecord();
            alert.setAlertType(2);
            alert.setConsultantId(consultantId);
            alert.setAlertContent(String.format("顾问【%s】连续 %d 天每日建档 ≥%d 人，疑似集中刷量或空档补录",
                    consultantName, GAP_DAYS, GAP_MIN_COUNT));
            alert.setAlertLevel(2);
            alert.setHandleStatus(0);
            alert.setCreateTime(LocalDateTime.now());
            save(alert);

            // 这条是审计顾问的，只推管理员
            workbenchPushService.pushAlert(alert, null);

            alertedConsultants.add(consultantId);
            count++;
        }
        log.info("【集中空档预警】本轮生成 {} 条", count);
        return count;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int scanConcentratedClose() {
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(CLOSE_DAYS - 1L);

        // 结案患者 + 结案时间 + 责任顾问
        List<Patient> closed = patientMapper.selectList(new LambdaQueryWrapper<Patient>()
                .select(Patient::getId, Patient::getCurrentConsultantId, Patient::getClosedAt)
                .isNotNull(Patient::getCurrentConsultantId)
                .isNotNull(Patient::getClosedAt)
                .ge(Patient::getClosedAt, start.atStartOfDay())
                .lt(Patient::getClosedAt, end.plusDays(1).atStartOfDay()));

        if (closed.isEmpty()) {
            return 0;
        }

        Map<Long, Map<LocalDate, Long>> agg = closed.stream()
                .collect(Collectors.groupingBy(Patient::getCurrentConsultantId,
                        Collectors.groupingBy(p -> p.getClosedAt().toLocalDate(), Collectors.counting())));

        Set<Long> alerted = alertRecordMapper()
                .selectList(new LambdaQueryWrapper<AlertRecord>()
                        .eq(AlertRecord::getAlertType, 4)
                        .eq(AlertRecord::getHandleStatus, 0))
                .stream().map(AlertRecord::getConsultantId).filter(Objects::nonNull).collect(Collectors.toSet());

        int count = 0;
        for (Map.Entry<Long, Map<LocalDate, Long>> entry : agg.entrySet()) {
            Long consultantId = entry.getKey();
            if (consultantId == null || alerted.contains(consultantId)) {
                continue;
            }
            Map<LocalDate, Long> daily = entry.getValue();
            boolean continuous = true;
            long total = 0;
            for (int i = 0; i < CLOSE_DAYS; i++) {
                long dailyCount = daily.getOrDefault(start.plusDays(i), 0L);
                total += dailyCount;
                if (dailyCount < CLOSE_MIN_COUNT) {
                    continuous = false;
                    break;
                }
            }
            if (!continuous) {
                continue;
            }

            AlertRecord alert = new AlertRecord();
            alert.setAlertType(4);
            alert.setConsultantId(consultantId);
            alert.setAlertContent(String.format("顾问【%s】连续 %d 天每日结案 ≥%d 人（共 %d 人），疑似集中结案转移患者，请核查",
                    getInChargeName(consultantId), CLOSE_DAYS, CLOSE_MIN_COUNT, total));
            alert.setAlertLevel(3);
            alert.setHandleStatus(0);
            alert.setCreateTime(LocalDateTime.now());
            save(alert);
            workbenchPushService.pushAlert(alert, null);

            alerted.add(consultantId);
            count++;
        }
        log.info("【集中结案预警】本轮生成 {} 条", count);
        return count;
    }

    // ==================== 私有方法 ====================

    private AlertRecordMapper alertRecordMapper() {
        return baseMapper;
    }

    private void applyScope(LambdaQueryWrapper<AlertRecord> wrapper) {
        Integer role = UserContext.getRole();
        Long currentUserId = UserContext.getUserId();
        if (role == null) {
            wrapper.eq(AlertRecord::getId, -1L);
        } else if (role == ROLE_DOCTOR) {
            wrapper.eq(AlertRecord::getConsultantId, currentUserId);
        } else if (role == ROLE_CONSULTANT) {
            wrapper.eq(AlertRecord::getConsultantId, currentUserId);
        } else if (role == ROLE_REGION_MANAGER) {
            // 区域经理：本区域患者相关预警（含集中结案这类"
            // patient_id 为空的预警，退到责任顾问的区域判断）
            List<Long> patientIds = regionScopeResolver.patientIds();
            List<Long> consultantIds = regionScopeResolver.consultantIds();
            if (patientIds.isEmpty() && consultantIds.isEmpty()) {
                wrapper.eq(AlertRecord::getId, -1L);
            } else {
                wrapper.and(w -> {
                    boolean hasPatient = !patientIds.isEmpty();
                    if (hasPatient) {
                        w.in(AlertRecord::getPatientId, patientIds);
                    }
                    if (!consultantIds.isEmpty()) {
                        if (hasPatient) {
                            w.or();
                        }
                        w.in(AlertRecord::getConsultantId, consultantIds);
                    }
                });
            }
        }
        // 管理员不加限制
    }

    private String getInChargeName(Long userId) {
        if (userId == null) {
            return "未知";
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            return "未知";
        }
        return user.getRealName() != null ? user.getRealName() : user.getUsername();
    }

    private List<AlertRecordVO> toVOList(List<AlertRecord> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> patientIds = list.stream().map(AlertRecord::getPatientId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Patient> patientMap = patientIds.isEmpty() ? Collections.emptyMap()
                : patientMapper.selectBatchIds(patientIds).stream()
                        .collect(Collectors.toMap(Patient::getId, p -> p, (a, b) -> a));

        List<Long> userIds = list.stream()
                .flatMap(a -> java.util.stream.Stream.of(a.getConsultantId(), a.getHandleUserId()))
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, User> userMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        return list.stream().map(a -> {
            AlertRecordVO vo = new AlertRecordVO();
            vo.setId(a.getId());
            vo.setAlertType(a.getAlertType());
            vo.setPatientId(a.getPatientId());
            Patient patient = patientMap.get(a.getPatientId());
            if (patient != null) {
                vo.setPatientName(patient.getRealName());
            }
            vo.setConsultantId(a.getConsultantId());
            vo.setConsultantName(displayName(userMap.get(a.getConsultantId())));
            vo.setAlertContent(a.getAlertContent());
            vo.setAlertLevel(a.getAlertLevel());
            vo.setHandleStatus(a.getHandleStatus());
            vo.setHandleUserId(a.getHandleUserId());
            vo.setHandleUserName(displayName(userMap.get(a.getHandleUserId())));
            vo.setHandleTime(a.getHandleTime());
            vo.setHandleRemark(a.getHandleRemark());
            vo.setCreateTime(a.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }

    private String displayName(User user) {
        if (user == null) {
            return null;
        }
        return user.getRealName() != null ? user.getRealName() : user.getUsername();
    }
}
