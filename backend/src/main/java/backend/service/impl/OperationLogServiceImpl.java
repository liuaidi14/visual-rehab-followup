package backend.service.impl;

import backend.common.UserContext;
import backend.dto.OperationLogQueryRequest;
import backend.dto.OperationLogVO;
import backend.dto.PageResult;
import backend.entity.OperationLog;
import backend.entity.User;
import backend.mapper.OperationLogMapper;
import backend.mapper.UserMapper;
import backend.service.OperationLogService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class OperationLogServiceImpl extends ServiceImpl<OperationLogMapper, OperationLog>
        implements OperationLogService {

    private static final Map<Integer, String> ROLE_NAMES = Map.of(
            1, "患者", 2, "康复顾问", 3, "医生", 4, "管理员", 5, "区域经理");

    @Autowired
    private UserMapper userMapper;

    @Override
    public PageResult<OperationLogVO> pageQuery(OperationLogQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 20
                : Math.min(request.getPageSize(), 200);

        LambdaQueryWrapper<OperationLog> wrapper = new LambdaQueryWrapper<>();
        if (request.getModule() != null && !request.getModule().isBlank()) {
            wrapper.eq(OperationLog::getModule, request.getModule());
        }
        if (request.getOperationType() != null && !request.getOperationType().isBlank()) {
            wrapper.eq(OperationLog::getOperationType, request.getOperationType());
        }
        if (request.getUserId() != null) {
            wrapper.eq(OperationLog::getUserId, request.getUserId());
        }
        if (request.getStartDate() != null) {
            wrapper.ge(OperationLog::getCreateTime, request.getStartDate().atStartOfDay());
        }
        if (request.getEndDate() != null) {
            wrapper.lt(OperationLog::getCreateTime, request.getEndDate().plusDays(1).atStartOfDay());
        }
        // 按姓名 / 工号搜索：先查用户，再按 id 过滤
        if (request.getKeyword() != null && !request.getKeyword().isBlank()) {
            String kw = request.getKeyword().trim();
            List<Long> userIds = userMapper.selectList(new LambdaQueryWrapper<User>()
                            .and(w -> w.like(User::getRealName, kw).or().like(User::getEmployeeNo, kw))
                            .select(User::getId))
                    .stream().map(User::getId).collect(Collectors.toList());
            if (userIds.isEmpty()) {
                wrapper.eq(OperationLog::getId, -1L);
            } else {
                wrapper.in(OperationLog::getUserId, userIds);
            }
        }
        wrapper.orderByDesc(OperationLog::getCreateTime);

        PageHelper.startPage(pageNum, pageSize);
        List<OperationLog> list = list(wrapper);
        PageInfo<OperationLog> pageInfo = new PageInfo<>(list);

        List<Long> ids = list.stream().map(OperationLog::getUserId).filter(Objects::nonNull)
                .distinct().collect(Collectors.toList());
        Map<Long, User> userMap = ids.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(ids).stream()
                        .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        List<OperationLogVO> voList = list.stream().map(l -> {
            OperationLogVO vo = new OperationLogVO();
            vo.setId(l.getId());
            vo.setUserId(l.getUserId());
            User u = userMap.get(l.getUserId());
            if (u != null) {
                // 演示账号多半没填姓名，退回账号名，避免审计表格出现整列空白
                vo.setUserName(u.getRealName() != null && !u.getRealName().isBlank()
                        ? u.getRealName() : u.getUsername());
                vo.setEmployeeNo(u.getEmployeeNo());
            }
            vo.setRoleType(l.getRoleType());
            vo.setRoleName(ROLE_NAMES.getOrDefault(l.getRoleType(), "未知"));
            vo.setModule(l.getModule());
            vo.setOperationType(l.getOperationType());
            vo.setTargetId(l.getTargetId());
            vo.setRequestMethod(l.getRequestMethod());
            vo.setRequestUrl(l.getRequestUrl());
            vo.setIpAddress(l.getIpAddress());
            vo.setUserAgent(l.getUserAgent());
            vo.setOperationDescription(l.getOperationDescription());
            vo.setStatus(l.getStatus());
            vo.setCreateTime(l.getCreateTime());
            return vo;
        }).collect(Collectors.toList());

        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), voList);
    }

    @Override
    public void record(String module, String operationType, Long targetId, String description) {
        try {
            OperationLog entity = new OperationLog();
            entity.setUserId(UserContext.getUserId());
            entity.setRoleType(UserContext.getRole());
            entity.setModule(module);
            entity.setOperationType(operationType);
            entity.setTargetId(targetId);
            entity.setOperationDescription(description);
            entity.setStatus(1);
            entity.setCreateTime(LocalDateTime.now());

            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest req = attrs.getRequest();
                entity.setRequestMethod(req.getMethod());
                entity.setRequestUrl(req.getRequestURI());
                entity.setIpAddress(clientIp(req));
                entity.setUserAgent(trim(req.getHeader("User-Agent"), 255));
            }
            save(entity);
        } catch (Exception e) {
            log.warn("写操作日志失败: {}", e.getMessage());
        }
    }

    private String clientIp(HttpServletRequest req) {
        String[] heads = {"X-Forwarded-For", "X-Real-IP", "Proxy-Client-IP"};
        for (String h : heads) {
            String v = req.getHeader(h);
            if (v != null && !v.isBlank() && !"unknown".equalsIgnoreCase(v)) {
                return v.split(",")[0].trim();
            }
        }
        return req.getRemoteAddr();
    }

    private String trim(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
