package backend.service.impl;

import backend.common.UserContext;
import backend.dto.PageResult;
import backend.dto.ResearchApplyRequest;
import backend.dto.ResearchDatasetVO;
import backend.entity.FollowupRecord;
import backend.entity.Patient;
import backend.entity.ResearchDataset;
import backend.entity.User;
import backend.mapper.FollowupRecordMapper;
import backend.mapper.PatientMapper;
import backend.mapper.ResearchDatasetMapper;
import backend.mapper.UserMapper;
import backend.service.OperationLogService;
import backend.service.ResearchDatasetService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 科研数据导出：需求要求「导出需审批」，因此下载链接在审批通过后才可用，
 * 且导出内容匿名化（不含姓名/手机号），并写入操作日志。
 */
@Slf4j
@Service
public class ResearchDatasetServiceImpl extends ServiceImpl<ResearchDatasetMapper, ResearchDataset>
        implements ResearchDatasetService {

    private static final int ROLE_CONSULTANT = 2;
    private static final int ROLE_DOCTOR = 3;
    private static final int ROLE_ADMIN = 4;

    private static final Map<Integer, String> STATUS_TEXT = Map.of(
            1, "待审批", 2, "已通过", 3, "已驳回");

    private static final Map<Integer, String> FOLLOWUP_TYPE = Map.of(
            1, "微信", 2, "电话", 3, "现场", 4, "自助打卡");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private PatientMapper patientMapper;

    @Autowired
    private FollowupRecordMapper followupRecordMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private OperationLogService operationLogService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long apply(ResearchApplyRequest request) {
        Integer role = UserContext.getRole();
        if (role == null || (role != ROLE_DOCTOR && role != ROLE_CONSULTANT && role != ROLE_ADMIN)) {
            throw new RuntimeException("当前角色无科研数据申请权限");
        }
        if (request.getPurpose() == null || request.getPurpose().isBlank()) {
            throw new RuntimeException("请填写研究用途，审批时需要说明");
        }

        ResearchDataset entity = new ResearchDataset();
        entity.setDoctorId(UserContext.getUserId());
        entity.setExtractStatus(1);
        try {
            entity.setExtractCondition(objectMapper.writeValueAsString(request));
        } catch (Exception e) {
            entity.setExtractCondition("{}");
        }
        entity.setCreateTime(LocalDateTime.now());
        entity.setUpdateTime(LocalDateTime.now());
        save(entity);

        operationLogService.record("research", "research_apply", entity.getId(),
                "提交科研数据导出申请：" + request.getPurpose());
        return entity.getId();
    }

    @Override
    public PageResult<ResearchDatasetVO> pageQuery(Integer pageNum, Integer pageSize, Integer status) {
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 100);
        Integer role = UserContext.getRole();

        LambdaQueryWrapper<ResearchDataset> wrapper = new LambdaQueryWrapper<>();
        if (role == null) {
            wrapper.eq(ResearchDataset::getId, -1L);
        } else if (role != ROLE_ADMIN) {
            wrapper.eq(ResearchDataset::getDoctorId, UserContext.getUserId());
        }
        if (status != null) {
            wrapper.eq(ResearchDataset::getExtractStatus, status);
        }
        wrapper.orderByAsc(ResearchDataset::getExtractStatus).orderByDesc(ResearchDataset::getCreateTime);

        PageHelper.startPage(pn, ps);
        List<ResearchDataset> list = list(wrapper);
        PageInfo<ResearchDataset> pageInfo = new PageInfo<>(list);

        List<Long> userIds = list.stream()
                .flatMap(r -> java.util.stream.Stream.of(r.getDoctorId(), r.getApproverId()))
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> nameMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .filter(u -> u.getRealName() != null)
                        .collect(Collectors.toMap(User::getId, User::getRealName, (a, b) -> a));

        List<ResearchDatasetVO> voList = list.stream().map(r -> {
            ResearchDatasetVO vo = new ResearchDatasetVO();
            vo.setId(r.getId());
            vo.setDoctorId(r.getDoctorId());
            vo.setDoctorName(nameMap.get(r.getDoctorId()));
            vo.setExtractStatus(r.getExtractStatus());
            vo.setExtractStatusText(STATUS_TEXT.getOrDefault(r.getExtractStatus(), "未知"));
            vo.setApproverId(r.getApproverId());
            vo.setApproverName(nameMap.get(r.getApproverId()));
            vo.setApproveRemark(r.getApproveRemark());
            vo.setDownloadable(r.getExtractStatus() != null && r.getExtractStatus() == 2);
            vo.setCreateTime(r.getCreateTime());
            vo.setUpdateTime(r.getUpdateTime());

            ResearchApplyRequest cond = parseCondition(r.getExtractCondition());
            if (cond != null) {
                vo.setPurpose(cond.getPurpose());
                vo.setDisease(cond.getDisease());
                vo.setStartDate(cond.getStartDate());
                vo.setEndDate(cond.getEndDate());
                StringBuilder sb = new StringBuilder();
                sb.append(cond.getDisease() == null || cond.getDisease().isBlank() ? "全部病种" : cond.getDisease());
                if (cond.getStartDate() != null || cond.getEndDate() != null) {
                    sb.append(" · ")
                            .append(cond.getStartDate() == null ? "最早" : cond.getStartDate())
                            .append(" ~ ")
                            .append(cond.getEndDate() == null ? "至今" : cond.getEndDate());
                }
                vo.setConditionText(sb.toString());
            }
            return vo;
        }).collect(Collectors.toList());

        return PageResult.of(pn, ps, pageInfo.getTotal(), voList);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void approve(Long id, boolean pass, String remark) {
        ResearchDataset entity = getById(id);
        if (entity == null) {
            throw new RuntimeException("申请不存在");
        }
        if (entity.getExtractStatus() != null && entity.getExtractStatus() != 1) {
            throw new RuntimeException("该申请已处理，不能重复审批");
        }
        entity.setExtractStatus(pass ? 2 : 3);
        entity.setApproverId(UserContext.getUserId());
        entity.setApproveRemark(remark);
        entity.setUpdateTime(LocalDateTime.now());
        updateById(entity);

        operationLogService.record("research", pass ? "research_approve" : "research_reject", id,
                (pass ? "通过" : "驳回") + "科研数据导出申请" + (remark == null || remark.isBlank() ? "" : "：" + remark));
    }

    @Override
    public String exportCsv(Long id) {
        ResearchDataset entity = getById(id);
        if (entity == null) {
            throw new RuntimeException("申请不存在");
        }
        Integer role = UserContext.getRole();
        if (role != null && role != ROLE_ADMIN && !UserContext.getUserId().equals(entity.getDoctorId())) {
            throw new RuntimeException("只能下载自己申请的数据集");
        }
        if (entity.getExtractStatus() == null || entity.getExtractStatus() != 2) {
            throw new RuntimeException("该申请尚未通过审批，暂不能下载");
        }

        ResearchApplyRequest cond = parseCondition(entity.getExtractCondition());
        LambdaQueryWrapper<Patient> patientWrapper = new LambdaQueryWrapper<>();
        if (cond != null && cond.getDisease() != null && !cond.getDisease().isBlank()) {
            patientWrapper.and(w -> w.eq(Patient::getPrimaryDisease, cond.getDisease())
                    .or().eq(Patient::getSecondaryDisease, cond.getDisease()));
        }
        // 只导出申请人权限范围内的患者，避免越过归属边界
        if (role != null && role == ROLE_DOCTOR) {
            patientWrapper.eq(Patient::getCurrentDoctorId, UserContext.getUserId());
        } else if (role != null && role == ROLE_CONSULTANT) {
            patientWrapper.eq(Patient::getCurrentConsultantId, UserContext.getUserId());
        }
        List<Patient> patients = patientMapper.selectList(patientWrapper);
        if (patients.isEmpty()) {
            operationLogService.record("research", "research_export", id, "下载科研数据集（无匹配数据）");
            return "\uFEFF患者编号,出生年份,主要诊断,次要诊断,随访日期,随访方式,训练依从性,训练完成度(%),是否异常,主诉摘要\n";
        }

        Map<Long, Patient> patientMap = patients.stream()
                .collect(Collectors.toMap(Patient::getId, p -> p, (a, b) -> a));

        LambdaQueryWrapper<FollowupRecord> fw = new LambdaQueryWrapper<FollowupRecord>()
                .in(FollowupRecord::getPatientId, patientMap.keySet())
                .orderByAsc(FollowupRecord::getPatientId)
                .orderByAsc(FollowupRecord::getFollowupDate);
        if (cond != null && cond.getStartDate() != null) {
            fw.ge(FollowupRecord::getFollowupDate, cond.getStartDate().atStartOfDay());
        }
        if (cond != null && cond.getEndDate() != null) {
            fw.lt(FollowupRecord::getFollowupDate, cond.getEndDate().plusDays(1).atStartOfDay());
        }
        List<FollowupRecord> records = followupRecordMapper.selectList(fw);

        StringBuilder sb = new StringBuilder();
        // BOM 让 Excel 直接按 UTF-8 打开
        sb.append("\uFEFF患者编号,出生年份,主要诊断,次要诊断,随访日期,随访方式,训练依从性,训练完成度(%),是否异常,主诉摘要\n");
        DateTimeFormatter df = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        for (FollowupRecord r : records) {
            Patient p = patientMap.get(r.getPatientId());
            if (p == null) {
                continue;
            }
            sb.append(csv(anonCode(p.getId()))).append(',')
                    .append(p.getBirthDate() == null ? "" : p.getBirthDate().getYear()).append(',')
                    .append(csv(p.getPrimaryDisease())).append(',')
                    .append(csv(p.getSecondaryDisease())).append(',')
                    .append(r.getFollowupDate() == null ? "" : df.format(r.getFollowupDate())).append(',')
                    .append(FOLLOWUP_TYPE.getOrDefault(r.getFollowupType(), "其他")).append(',')
                    .append(r.getComplianceScore() == null ? "" : r.getComplianceScore()).append(',')
                    .append(r.getCompletionRate() == null ? "" : r.getCompletionRate()).append(',')
                    .append(r.getIsAbnormal() != null && r.getIsAbnormal() == 1 ? "是" : "否").append(',')
                    .append(csv(firstLine(r.getSymptomText(), r.getContentSummary()))).append('\n');
        }

        operationLogService.record("research", "research_export", id,
                "下载科研数据集，共 " + records.size() + " 条随访记录");
        return sb.toString();
    }

    // ==================== 私有方法 ====================

    /** 匿名编号：不含姓名手机号，仍可按患者纵向追踪 */
    private String anonCode(Long patientId) {
        return String.format("P%05d", patientId);
    }

    private ResearchApplyRequest parseCondition(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ResearchApplyRequest.class);
        } catch (Exception e) {
            log.warn("解析导出条件失败: {}", e.getMessage());
            return null;
        }
    }

    private String firstLine(String a, String b) {
        String s = a != null && !a.isBlank() ? a : b;
        if (s == null) {
            return "";
        }
        String one = s.replace("\r", " ").replace("\n", " ").trim();
        return one.length() > 60 ? one.substring(0, 60) : one;
    }

    private String csv(String v) {
        if (v == null) {
            return "";
        }
        String s = v.replace("\"", "\"\"");
        if (Arrays.asList(",", "\"", "\n").stream().anyMatch(s::contains)) {
            return "\"" + s + "\"";
        }
        return s;
    }
}
