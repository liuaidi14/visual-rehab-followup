package backend.service.impl;

import backend.dto.PageResult;
import backend.dto.ScheduleQueryRequest;
import backend.dto.ScheduleSaveRequest;
import backend.dto.ScheduleVO;
import backend.entity.Hospital;
import backend.entity.Schedule;
import backend.entity.User;
import backend.mapper.HospitalMapper;
import backend.mapper.ScheduleMapper;
import backend.mapper.UserMapper;
import backend.service.ScheduleService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class ScheduleServiceImpl extends ServiceImpl<ScheduleMapper, Schedule> implements ScheduleService {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private HospitalMapper hospitalMapper;

    @Override
    public PageResult<ScheduleVO> pageQuery(ScheduleQueryRequest request) {
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 10 : Math.min(request.getPageSize(), 100);

        LambdaQueryWrapper<Schedule> wrapper = buildWrapper(request.getUserId(), request.getHospitalId(),
                request.getStartDate(), request.getEndDate(), request.getShiftType());
        wrapper.orderByAsc(Schedule::getScheduleDate);

        PageHelper.startPage(pageNum, pageSize);
        List<Schedule> list = list(wrapper);
        PageInfo<Schedule> pageInfo = new PageInfo<>(list);
        return PageResult.of(pageNum, pageSize, pageInfo.getTotal(), toVOList(list));
    }

    @Override
    public List<ScheduleVO> listByRange(Long userId, LocalDate startDate, LocalDate endDate) {
        LambdaQueryWrapper<Schedule> wrapper = buildWrapper(userId, null, startDate, endDate, null);
        wrapper.orderByAsc(Schedule::getScheduleDate);
        return toVOList(list(wrapper));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(ScheduleSaveRequest request) {
        if (request.getUserId() == null) {
            throw new RuntimeException("请选择排班人员");
        }
        if (request.getScheduleDate() == null) {
            throw new RuntimeException("请选择排班日期");
        }
        User user = userMapper.selectById(request.getUserId());
        if (user == null) {
            throw new RuntimeException("排班人员不存在");
        }
        long exists = count(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getUserId, request.getUserId())
                .eq(Schedule::getScheduleDate, request.getScheduleDate())
                .eq(Schedule::getStatus, 1));
        if (exists > 0) {
            throw new RuntimeException("该人员当天已有排班，请先取消原排班");
        }

        Schedule schedule = new Schedule();
        schedule.setUserId(request.getUserId());
        schedule.setScheduleDate(request.getScheduleDate());
        schedule.setShiftType(request.getShiftType() == null ? 4 : request.getShiftType());
        schedule.setHospitalId(request.getHospitalId());
        schedule.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        schedule.setRemark(request.getRemark());
        schedule.setDeleted(0);
        schedule.setCreateTime(LocalDateTime.now());
        schedule.setUpdateTime(LocalDateTime.now());
        save(schedule);
        return schedule.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, ScheduleSaveRequest request) {
        Schedule existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("排班记录不存在");
        }
        Schedule schedule = new Schedule();
        schedule.setId(id);
        schedule.setScheduleDate(request.getScheduleDate());
        schedule.setShiftType(request.getShiftType());
        schedule.setHospitalId(request.getHospitalId());
        schedule.setStatus(request.getStatus());
        schedule.setRemark(request.getRemark());
        schedule.setUpdateTime(LocalDateTime.now());
        updateById(schedule);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Schedule existing = getById(id);
        if (existing == null) {
            throw new RuntimeException("排班记录不存在");
        }
        removeById(id);
    }

    // ==================== 私有方法 ====================

    private LambdaQueryWrapper<Schedule> buildWrapper(Long userId, Long hospitalId,
                                                       LocalDate startDate, LocalDate endDate,
                                                       Integer shiftType) {
        LambdaQueryWrapper<Schedule> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(Schedule::getUserId, userId);
        }
        if (hospitalId != null) {
            wrapper.eq(Schedule::getHospitalId, hospitalId);
        }
        if (startDate != null) {
            wrapper.ge(Schedule::getScheduleDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(Schedule::getScheduleDate, endDate);
        }
        if (shiftType != null) {
            wrapper.eq(Schedule::getShiftType, shiftType);
        }
        return wrapper;
    }

    private List<ScheduleVO> toVOList(List<Schedule> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> userIds = list.stream().map(Schedule::getUserId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, User> userMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        List<Long> hospitalIds = list.stream().map(Schedule::getHospitalId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> hospitalNameMap = hospitalIds.isEmpty() ? Collections.emptyMap()
                : hospitalMapper.selectBatchIds(hospitalIds).stream()
                        .collect(Collectors.toMap(Hospital::getId, Hospital::getHospitalName, (a, b) -> a));

        return list.stream().map(s -> {
            ScheduleVO vo = new ScheduleVO();
            vo.setId(s.getId());
            vo.setUserId(s.getUserId());
            User user = userMap.get(s.getUserId());
            if (user != null) {
                vo.setUserName(user.getRealName() != null ? user.getRealName() : user.getUsername());
            }
            vo.setScheduleDate(s.getScheduleDate());
            vo.setShiftType(s.getShiftType());
            vo.setHospitalId(s.getHospitalId());
            vo.setHospitalName(hospitalNameMap.get(s.getHospitalId()));
            vo.setStatus(s.getStatus());
            vo.setRemark(s.getRemark());
            vo.setCreateTime(s.getCreateTime());
            return vo;
        }).collect(Collectors.toList());
    }
}
