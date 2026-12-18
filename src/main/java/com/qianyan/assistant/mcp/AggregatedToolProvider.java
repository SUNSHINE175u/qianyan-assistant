package com.qianyan.assistant.mcp;

import com.qianyan.assistant.agent.tool.LocalToolProvider;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 统一 ToolProvider：本地 @Tool 与 MCP 工具聚合为同一份工具清单，
 * Agent 无需感知工具来源。重名时本地工具优先。
 */
@Component
public class AggregatedToolProvider implements ToolProvider {

    private final LocalToolProvider localToolProvider;
    private final McpClientManager mcpClientManager;

    public AggregatedToolProvider(LocalToolProvider localToolProvider, McpClientManager mcpClientManager) {
        this.localToolProvider = localToolProvider;
        this.mcpClientManager = mcpClientManager;
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        Map<ToolSpecification, ToolExecutor> merged = new LinkedHashMap<>();
        // 本地工具优先占位
        merged.putAll(localToolProvider.provideTools(request).tools());
        // MCP 工具：重名跳过
        for (Map.Entry<ToolSpecification, ToolExecutor> e : mcpClientManager.provideTools(request).tools().entrySet()) {
            boolean conflict = merged.keySet().stream()
                    .anyMatch(s -> s.name().equals(e.getKey().name()));
            if (!conflict) {
                merged.put(e.getKey(), e.getValue());
            }
        }
        return ToolProviderResult.builder().addAll(merged).build();
    }
}