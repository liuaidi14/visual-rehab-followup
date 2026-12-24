package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预警规则与阈值配置（后台可维护）
 */
@Data
@TableName("alert_rules")
public class AlertRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String ruleCode;

    private String ruleName;

    private Integer alertType;

    private Integer alertLevel;

    /** 阈值/权重/切点 JSON */
    private String paramsJson;

    /** 依据说明（业务口径 / 文献 / 待访谈校准） */
    private String basisText;

    private String basisSource;

    private Integer enabled;

    private Long updateUserId;

    private LocalDateTime updateTime;
}
