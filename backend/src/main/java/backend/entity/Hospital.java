package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("hospitals")
public class Hospital {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String hospitalName;
    private String regionCode;
    private String address;
    private String contactName;
    private String contactPhone;
    private Integer status; // 1-启用，0-停用
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
