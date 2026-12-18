package com.qianyan.assistant.model;

import com.qianyan.assistant.config.QwenProperties;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Qwen 模型装配：DashScope 的 OpenAI 兼容端点。
 * Chat / StreamingChat 供 Agent 与 QA 对整理使用；Embedding 供双路检索与入库向量化。
 * 精排（qwen3-rerank）走 DashScope 原生协议，见 {@link RerankClient}。
 */
@Configuration
public class ModelConfig {

    private static final Logger log = LoggerFactory.getLogger(ModelConfig.class);

    @Bean
    public ChatModel chatModel(QwenProperties props) {
        warnIfNoKey(props);
        return OpenAiChatModel.builder()
                .baseUrl(props.baseUrl())
                .apiKey(props.apiKey())
                .modelName(props.chatModel())
                .temperature(props.temperature())
                .timeout(Duration.ofSeconds(props.timeoutSeconds()))
                .build();
    }

    @Bean
    public StreamingChatModel streamingChatModel(QwenProperties props) {
        return OpenAiStreamingChatModel.builder()
                .baseUrl(props.baseUrl())
                .apiKey(props.apiKey())
                .modelName(props.streamingChatModel())
                .temperature(props.temperature())
                .timeout(Duration.ofSeconds(props.timeoutSeconds()))
                .build();
    }

    @Bean
    public EmbeddingModel embeddingModel(QwenProperties props) {
        return OpenAiEmbeddingModel.builder()
                .baseUrl(props.baseUrl())
                .apiKey(props.apiKey())
                .modelName(props.embeddingModel())
                .dimensions(props.embeddingDimensions())
                .timeout(Duration.ofSeconds(props.timeoutSeconds()))
                .build();
    }

    private void warnIfNoKey(QwenProperties props) {
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            log.warn("DASHSCOPE_API_KEY 未配置：模型调用将失败，请先设置环境变量");
        }
    }
}