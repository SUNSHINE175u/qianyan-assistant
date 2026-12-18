package com.qianyan.assistant.web;

import com.qianyan.assistant.agent.Assistant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/**
 * 问答主入口。
 * POST /api/chat        SSE 流式：token / tool / done / error 事件
 * POST /api/chat/sync   同步返回（调试用）
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    private static final long SSE_TIMEOUT_MS = 180_000;

    private final Assistant assistant;

    public ChatController(Assistant assistant) {
        this.assistant = assistant;
    }

    public record ChatRequest(String sessionId, String message) {
    }

    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody ChatRequest request) {
        String sessionId = request.sessionId() == null || request.sessionId().isBlank()
                ? UUID.randomUUID().toString()
                : request.sessionId();
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);

        assistant.chatStream(sessionId, request.message())
                .onPartialResponse(token -> send(emitter, "token", token))
                .onToolExecuted(execution -> send(emitter, "tool", Map.of(
                        "name", execution.request().name(),
                        "failed", execution.hasFailed())))
                .onCompleteResponse(response -> {
                    send(emitter, "done", Map.of(
                            "sessionId", sessionId,
                            "text", response.aiMessage().text() == null ? "" : response.aiMessage().text()));
                    emitter.complete();
                })
                .onError(error -> {
                    log.error("问答流式输出失败 sessionId={}", sessionId, error);
                    send(emitter, "error", String.valueOf(error.getMessage()));
                    emitter.completeWithError(error);
                })
                .start();
        return emitter;
    }

    @PostMapping("/sync")
    public Map<String, String> chatSync(@RequestBody ChatRequest request) {
        String sessionId = request.sessionId() == null || request.sessionId().isBlank()
                ? UUID.randomUUID().toString()
                : request.sessionId();
        String answer = assistant.chat(sessionId, request.message());
        return Map.of("sessionId", sessionId, "answer", answer);
    }

    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException | IllegalStateException e) {
            log.debug("SSE 发送失败（客户端可能已断开）: {}", e.getMessage());
        }
    }
}