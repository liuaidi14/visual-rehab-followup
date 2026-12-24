package backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预警对应的 RAG 个性化干预建议
 */
@Data
@TableName("alert_interventions")
public class AlertIntervention {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long alertId;

    private Long patientId;

    private String queryText;

    private String suggestion;

    /** 引用片段 JSON: [{chunkId, code, title, score}] */
    private String refsJson;

    /** rag / rule */
    private String source;

    private LocalDateTime createTime;
}
