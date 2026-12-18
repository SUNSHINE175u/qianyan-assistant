package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 运行时增量入库（kb-curator 执行端）参数。 */
@ConfigurationProperties(prefix = "qianyan.ingestion")
public record IngestionProperties(
        @DefaultValue("0.55") double dupThreshold,
        @DefaultValue("8") int qaMaxPairs,
        @DefaultValue("100") int chunkMinChars,
        @DefaultValue("1500") int chunkMaxChars,
        @DefaultValue("./data/docs") String docStorageDir) {
}
