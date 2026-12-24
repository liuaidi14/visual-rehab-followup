package backend.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识库检索调试/评测结果
 */
@Data
public class RagSearchResultVO {

    private String mode;
    private String query;
    private Boolean hit;
    private String refuseReason;
    private Double finalTopScore;
    private Double denseTopScore;
    private Boolean degraded;
    private List<String> degradeReasons = new ArrayList<>();
    private List<String> rewrittenQueries = new ArrayList<>();
    private Boolean rewriteTriggered;
    private Boolean rerankApplied;
    private Integer retrieveMs;
    private Integer rewriteMs;
    private Integer rerankMs;
    private List<RagSearchHitVO> chunks = new ArrayList<>();
}
