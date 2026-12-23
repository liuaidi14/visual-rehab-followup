package backend.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("research_datasets")
public class ResearchDataset {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long doctorId;
    private String extractCondition; // 提取条件JSON
    private Integer extractStatus; // 1-待审批，2-已通过，3-已驳回
    private Long approverId;
    private String approveRemark;
    private String downloadUrl; // OSS地址
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}