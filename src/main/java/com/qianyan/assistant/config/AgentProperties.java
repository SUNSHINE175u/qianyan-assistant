package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Agent 编排参数。 */
@ConfigurationProperties(prefix = "qianyan.agent")
public record AgentProperties(
        @DefaultValue("5") int maxToolLoops,
        @DefaultValue("20") int memoryWindow,
        @DefaultValue("24") int memoryTtlHours) {
}
