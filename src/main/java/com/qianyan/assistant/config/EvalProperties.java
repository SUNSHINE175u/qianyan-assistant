package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/** Ragas 评测侧车配置。 */
@ConfigurationProperties(prefix = "qianyan.eval")
public record EvalProperties(
        @DefaultValue("./eval/dataset.jsonl") String datasetPath,
        @DefaultValue("./eval/runs") String outputDir,
        @DefaultValue("python") String pythonExecutable,
        @DefaultValue("./eval/ragas_eval.py") String sidecarScript,
        @DefaultValue({"知识库未覆盖", "无法回答", "没有相关资料", "未找到相关"}) List<String> refusalMarkers) {
}
