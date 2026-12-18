package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 两阶段混合检索管线参数（问答 / 查重 / 评测三方共用）。 */
@ConfigurationProperties(prefix = "qianyan.retrieval")
public record RetrievalProperties(
        @DefaultValue("20") int recallTopK,
        @DefaultValue("60") int rrfK,
        @DefaultValue("30") int rerankCandidates,
        @DefaultValue("0.35") double rerankThreshold,
        @DefaultValue("5") int maxResults,
        @DefaultValue("3000") long recallTimeoutMs,
        @DefaultValue("900") long cacheTtlSeconds,
        @DefaultValue("title_path || ' ' || content") String bm25Fields,
        @DefaultValue("true") boolean debugEnabled) {
}
