package backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 发送一条消息给 AI 助手
 */
@Data
public class AiChatRequest {

    @Schema(description = "会话 ID，为空则新建会话")
    private Long conversationId;

    @Schema(description = "用户发送的内容", requiredMode = Schema.RequiredMode.REQUIRED)
    private String content;

    @Schema(description = "关联患者 ID（顾问/医生代患者咨询时传）")
    private Long patientId;
}
