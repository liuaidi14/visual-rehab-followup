package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("schedules")
public class Schedule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private LocalDate scheduleDate;
    private Integer shiftType; // 1-早班，2-中班，3-晚班，4-全天
    private Long hospitalId;
    private Integer status; // 1-生效，0-取消
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
