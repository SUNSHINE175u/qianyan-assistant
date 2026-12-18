package com.qianyan.assistant.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.qianyan.assistant.agent.Assistant;
import com.qianyan.assistant.config.EvalProperties;
import com.qianyan.assistant.config.RetrievalProperties;
import com.qianyan.assistant.retrieval.RetrievalPipeline;
import com.qianyan.assistant.retrieval.RetrievedChunk;
import com.qianyan.assistant.retrieval.SearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * Ragas 评测编排（侧车模式）：
 * 1. Java 侧执行 181 题评测集：检索 Hit@1/Hit@5 + 负样本拒答率；
 * 2. 导出“问题+上下文+答案+golden”JSONL 给 Python/Ragas 侧车计算生成质量指标；
 * 3. 报告落盘 eval/runs/{runId}/，配置快照保证可复现对比。
 *
 * 评测检索与线上问答共用 RetrievalPipeline（同参数），且不走缓存。
 */
@Service
public class EvalService {

    private static final Logger log = LoggerFactory.getLogger(EvalService.class);

    private final RetrievalPipeline pipeline;
    private final Assistant assistant;
    private final EvalProperties evalProps;
    private final RetrievalProperties retrievalProps;
    private final ExecutorService evalExecutor;
    private final ObjectMapper mapper = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

    private final Map<String, String> status = new ConcurrentHashMap<>();
    private final Map<String, EvalReport> reports = new ConcurrentHashMap<>();

    public EvalService(RetrievalPipeline pipeline, Assistant assistant,
                       EvalProperties evalProps, RetrievalProperties retrievalProps,
                       @Qualifier("evalExecutor") ExecutorService evalExecutor) {
        this.pipeline = pipeline;
        this.assistant = assistant;
        this.evalProps = evalProps;
        this.retrievalProps = retrievalProps;
        this.evalExecutor = evalExecutor;
    }

    /** 异步提交一轮评测，返回 runId。generate=true 时同时生成答案（供 Ragas 生成质量指标）。 */
    public String submit(boolean generate, boolean sidecar) {
        String runId = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        status.put(runId, "RUNNING");
        evalExecutor.execute(() -> {
            try {
                EvalReport report = run(runId, generate);
                reports.put(runId, report);
                status.put(runId, "DONE");
                if (sidecar) {
                    launchSidecar(runId);
                }
            } catch (Exception e) {
                log.error("评测运行失败 runId={}", runId, e);
                status.put(runId, "FAILED: " + e.getMessage());
            }
        });
        return runId;
    }

    public String status(String runId) {
        return status.getOrDefault(runId, "UNKNOWN");
    }

    public EvalReport report(String runId) {
        return reports.get(runId);
    }

    private EvalReport run(String runId, boolean generate) throws Exception {
        List<EvalQuestion> questions = loadDataset();
        log.info("评测开始 runId={} 题数={} generate={}", runId, questions.size(), generate);

        List<EvalReport.Detail> details = new ArrayList<>();
        List<Map<String, Object>> exportRows = new ArrayList<>();
        int answerable = 0, hit1 = 0, hit5 = 0;
        int negative = 0, refusalCorrect = 0;

        for (EvalQuestion q : questions) {
            SearchResult sr = pipeline.search(q.question(), false);
            List<RetrievedChunk> chunks = sr.chunks();

            boolean h1 = !chunks.isEmpty() && matches(q, chunks.get(0));
            boolean h5 = chunks.stream().limit(5).anyMatch(c -> matches(q, c));
            boolean refused = chunks.isEmpty();

            String answer = null;
            if (generate) {
                answer = assistant.chat("eval-" + runId + "-" + q.id(), q.question());
                if (q.isNegative()) {
                    refused = refused || containsRefusalMarker(answer);
                }
            }

            if (q.isNegative()) {
                negative++;
                if (refused) refusalCorrect++;
            } else {
                answerable++;
                if (h1) hit1++;
                if (h5) hit5++;
            }

            details.add(new EvalReport.Detail(q.id(), q.question(), q.expected(), h1, h5, refused, answer));
            exportRows.add(exportRow(q, chunks, answer, refused, h1, h5));
        }

        // 落盘：报告 + Ragas 侧车输入
        Path runDir = Path.of(evalProps.outputDir(), runId);
        Files.createDirectories(runDir);
        EvalReport report = new EvalReport(runId, LocalDateTime.now().toString(), configSnapshot(),
                answerable, negative,
                answerable == 0 ? 0 : (double) hit1 / answerable,
                answerable == 0 ? 0 : (double) hit5 / answerable,
                refusalCorrect, negative, details);
        mapper.writerWithDefaultPrettyPrinter().writeValue(runDir.resolve("report.json").toFile(), report);
        try (var writer = Files.newBufferedWriter(runDir.resolve("export.jsonl"), StandardCharsets.UTF_8)) {
            for (Map<String, Object> row : exportRows) {
                writer.write(mapper.writeValueAsString(row));
                writer.write('\n');
            }
        }
        log.info("评测完成 runId={} Hit@1={} Hit@5={} 拒答={}/{}", runId,
                report.hit1Rate(), report.hit5Rate(), refusalCorrect, negative);
        return report;
    }

    private boolean matches(EvalQuestion q, RetrievedChunk c) {
        if (!q.chunkIds().isEmpty()) return q.chunkIds().contains(c.chunkId());
        if (!q.docIds().isEmpty()) return q.docIds().contains(c.docId());
        return false; // 无 golden 标注视为未命中（数据集需补全标注）
    }

    private boolean containsRefusalMarker(String answer) {
        if (answer == null) return false;
        return evalProps.refusalMarkers().stream().anyMatch(answer::contains);
    }

    private Map<String, Object> exportRow(EvalQuestion q, List<RetrievedChunk> chunks,
                                          String answer, boolean refused, boolean h1, boolean h5) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", q.id());
        row.put("question", q.question());
        row.put("contexts", chunks.stream().map(RetrievedChunk::content).toList());
        row.put("answer", answer);
        row.put("ground_truth", q.groundTruth());
        row.put("expected", q.expected());
        row.put("refused", refused);
        row.put("hit1", h1);
        row.put("hit5", h5);
        return row;
    }

    private Map<String, Object> configSnapshot() {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("recall_top_k", retrievalProps.recallTopK());
        cfg.put("rrf_k", retrievalProps.rrfK());
        cfg.put("rerank_candidates", retrievalProps.rerankCandidates());
        cfg.put("rerank_threshold", retrievalProps.rerankThreshold());
        cfg.put("max_results", retrievalProps.maxResults());
        return cfg;
    }

    private List<EvalQuestion> loadDataset() throws Exception {
        Path path = Path.of(evalProps.datasetPath());
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("评测集不存在: " + path.toAbsolutePath());
        }
        List<EvalQuestion> questions = new ArrayList<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            questions.add(mapper.readValue(line, EvalQuestion.class));
        }
        return questions;
    }

    /** 启动 Python/Ragas 侧车（异步进程，输出重定向到日志文件）。 */
    private void launchSidecar(String runId) {
        try {
            Path runDir = Path.of(evalProps.outputDir(), runId);
            ProcessBuilder pb = new ProcessBuilder(
                    evalProps.pythonExecutable(),
                    Path.of(evalProps.sidecarScript()).toAbsolutePath().toString(),
                    runDir.resolve("export.jsonl").toAbsolutePath().toString(),
                    runDir.resolve("ragas-metrics.json").toAbsolutePath().toString());
            pb.redirectOutput(runDir.resolve("sidecar.log").toFile());
            pb.redirectErrorStream(true);
            pb.start();
            log.info("Ragas 侧车已启动 runId={}", runId);
        } catch (Exception e) {
            log.warn("Ragas 侧车启动失败（不影响检索指标报告）: {}", e.getMessage());
        }
    }
}
