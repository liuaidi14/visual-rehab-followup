package backend.controller;

import backend.common.Result;
import backend.common.UserContext;
import backend.controller.support.SseAiStreamHandler;
import backend.dto.AiChatRequest;
import backend.dto.AiChatResponse;
import backend.dto.AiConversationQueryRequest;
import backend.dto.AiFeedbackRequest;
import backend.dto.AiConversationVO;
import backend.dto.AiMessageVO;
import backend.dto.AiTransferRequest;
import backend.dto.PageResult;
import backend.service.AiChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * AI 康复助手（视觉康复随访问答）
 */
@Tag(name = "AI 康复助手")
@RestController
@RequestMapping("/ai")
public class AiChatController {

    @Autowired
    private AiChatService aiChatService;

    @Autowired
    private ThreadPoolTaskExecutor aiStreamExecutor;

    @Operation(summary = "发送消息（多轮对话）",
            description = "conversationId 为空则新建会话；命中自伤/自杀风险时自动转人工并生成紧急预警")
    @PostMapping("/chat")
    public Result<AiChatResponse> chat(@RequestBody AiChatRequest request) {
        return Result.success(aiChatService.chat(request));
    }

    @Operation(summary = "发送消息（SSE 流式）",
            description = "逐字下发：event=meta / delta / done / error，data 均为 JSON 字符串")
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody AiChatRequest request) {
        SseEmitter emitter = new SseEmitter(180_000L);
        // UserContext 是 ThreadLocal，异步线程取不到，先在本线程捕获
        Long userId = UserContext.getUserId();
        Integer role = UserContext.getRole();
        SseAiStreamHandler handler = new SseAiStreamHandler(emitter);

        emitter.onTimeout(() -> emitter.complete());
        emitter.onError(e -> emitter.complete());

        aiStreamExecutor.execute(() -> {
            UserContext.setUserId(userId);
            UserContext.setRole(role);
            try {
                aiChatService.chatStream(request, handler);
            } catch (Exception e) {
                handler.onError(e.getMessage());
            } finally {
                UserContext.clear();
            }
        });
        return emitter;
    }

    @Operation(summary = "AI 回答反馈（点赞/点踩）", description = "rating: 1 有帮助 / -1 没帮助；同一用户重复提交覆盖旧值")
    @PostMapping("/message/{id}/feedback")
    public Result<String> feedback(@PathVariable Long id, @RequestBody AiFeedbackRequest request) {
        aiChatService.submitFeedback(id, request);
        return Result.success("感谢反馈");
    }

    @Operation(summary = "当前 AI 运行模式", description = "未配置 DASHSCOPE_API_KEY 时为本地知识库模式")
    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(aiChatService.status());
    }

    @Operation(summary = "我的会话列表")
    @GetMapping("/conversations")
    public Result<PageResult<AiConversationVO>> conversations(AiConversationQueryRequest request) {
        return Result.success(aiChatService.pageConversations(request));
    }

    @Operation(summary = "会话详情")
    @GetMapping("/conversation/{id}")
    public Result<AiConversationVO> conversation(
            @Parameter(description = "会话 ID") @PathVariable Long id) {
        return Result.success(aiChatService.getConversation(id));
    }

    @Operation(summary = "会话消息历史（时间正序）")
    @GetMapping("/conversation/{id}/messages")
    public Result<List<AiMessageVO>> messages(
            @Parameter(description = "会话 ID") @PathVariable Long id) {
        return Result.success(aiChatService.listMessages(id));
    }

    @Operation(summary = "删除会话")
    @DeleteMapping("/conversation/{id}")
    public Result<String> deleteConversation(
            @Parameter(description = "会话 ID") @PathVariable Long id) {
        aiChatService.deleteConversation(id);
        return Result.success("删除成功");
    }

    @Operation(summary = "转人工", description = "把本次对话交给随访顾问跟进")
    @PutMapping("/conversation/{id}/transfer")
    public Result<String> transfer(
            @Parameter(description = "会话 ID") @PathVariable Long id,
            @RequestBody(required = false) AiTransferRequest request) {
        aiChatService.transferToHuman(id, request == null ? null : request.getReason());
        return Result.success("已转人工，随访顾问会尽快联系你");
    }

    @Operation(summary = "标记转人工已跟进", description = "顾问处理后调用，会话从工作台待办中移除")
    @PutMapping("/conversation/{id}/transfer/handle")
    public Result<String> handleTransfer(
            @Parameter(description = "会话 ID") @PathVariable Long id) {
        aiChatService.handleTransfer(id);
        return Result.success("已标记跟进完成");
    }

    @Operation(summary = "结束会话")
    @PutMapping("/conversation/{id}/close")
    public Result<String> close(
            @Parameter(description = "会话 ID") @PathVariable Long id) {
        aiChatService.closeConversation(id);
        return Result.success("会话已结束");
    }
}
