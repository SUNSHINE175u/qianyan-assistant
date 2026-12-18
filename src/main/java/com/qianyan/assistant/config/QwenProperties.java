package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Qwen / DashScope 模型接入配置。 */
@ConfigurationProperties(prefix = "qianyan.qwen")
public record QwenProperties(
        String apiKey,
        @DefaultValue("https://dashscope.aliyuncs.com/compatible-mode/v1") String baseUrl,
        @DefaultValue("qwen-plus") String chatModel,
        @DefaultValue("qwen-plus") String streamingChatModel,
        @DefaultValue("text-embedding-v4") String embeddingModel,
        @DefaultValue("1024") int embeddingDimensions,
        @DefaultValue("0.3") double temperature,
        @DefaultValue("60") int timeoutSeconds,
        @DefaultValue Rerank rerank) {

    /** DashScope 原生 rerank 端点（qwen3-rerank，非 OpenAI 兼容协议）。 */
    public record Rerank(
            @DefaultValue("https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank") String url,
            @DefaultValue("qwen3-rerank") String model,
            @DefaultValue("5") int timeoutSeconds) {
    }
}
