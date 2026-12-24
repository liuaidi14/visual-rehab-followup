package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 依从性风险评分日快照
 */
@Data
@TableName("patient_risk_snapshots")
public class PatientRiskSnapshot {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long patientId;

    /** 0-100，越高风险越高 */
    private Integer score;

    /** 0-无风险 1-普通 2-重要 3-紧急 */
    private Integer riskLevel;

    private String factorsJson;

    private LocalDate evalDate;

    private LocalDateTime createTime;
}
