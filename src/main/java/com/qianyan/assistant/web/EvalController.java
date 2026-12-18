package com.qianyan.assistant.web;

import com.qianyan.assistant.eval.EvalReport;
import com.qianyan.assistant.eval.EvalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 评测接口：
 * POST /api/eval/run?generate=false&sidecar=false  异步提交，返回 runId
 * GET  /api/eval/report/{runId}                    报告（未完成返回 202 + 状态）
 */
@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final EvalService evalService;

    public EvalController(EvalService evalService) {
        this.evalService = evalService;
    }

    @PostMapping("/run")
    public Map<String, String> run(@RequestParam(defaultValue = "false") boolean generate,
                                   @RequestParam(defaultValue = "false") boolean sidecar) {
        String runId = evalService.submit(generate, sidecar);
        return Map.of("runId", runId, "status", "RUNNING");
    }

    @GetMapping("/report/{runId}")
    public ResponseEntity<Object> report(@PathVariable String runId) {
        EvalReport report = evalService.report(runId);
        if (report != null) {
            return ResponseEntity.ok(report);
        }
        String status = evalService.status(runId);
        if ("UNKNOWN".equals(status)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.accepted().body(Map.of("runId", runId, "status", status));
    }
}