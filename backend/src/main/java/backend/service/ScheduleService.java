package backend.service;

import backend.dto.PageResult;
import backend.dto.ScheduleQueryRequest;
import backend.dto.ScheduleSaveRequest;
import backend.dto.ScheduleVO;
import backend.entity.Schedule;
import com.baomidou.mybatisplus.extension.service.IService;

import java.time.LocalDate;
import java.util.List;

public interface ScheduleService extends IService<Schedule> {

    PageResult<ScheduleVO> pageQuery(ScheduleQueryRequest request);

    /** 日历视图：某月排班（不传 userId 则查全部） */
    List<ScheduleVO> listByRange(Long userId, LocalDate startDate, LocalDate endDate);

    Long create(ScheduleSaveRequest request);

    void update(Long id, ScheduleSaveRequest request);

    void delete(Long id);
}
