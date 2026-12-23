package backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 转人工请求
 */
@Data
public class AiTransferRequest {

    @Schema(description = "转人工原因，可为空")
    private String reason;
}
