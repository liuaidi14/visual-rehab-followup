package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("blacklist")
public class Blacklist {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer targetType; // 1-手机号，2-身份证，3-微信openid，4-姓名
    private String targetValue;
    private String reason;
    private Long operatorId;
    private Integer status; // 1-生效，0-解除
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
