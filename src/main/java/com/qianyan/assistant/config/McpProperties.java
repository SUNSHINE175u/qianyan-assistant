package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 外部 MCP Server（Streamable HTTP）配置。 */
@ConfigurationProperties(prefix = "qianyan.mcp")
public record McpProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("http://localhost:3000/mcp") String url,
        @DefaultValue("8") int timeoutSeconds,
        @DefaultValue("") String toolNamePrefix) {
}
