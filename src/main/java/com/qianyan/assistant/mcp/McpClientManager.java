package com.qianyan.assistant.mcp;

import com.qianyan.assistant.config.McpProperties;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 外部 MCP Server 接入（Streamable HTTP）。
 * - 懒初始化：首次需要工具时才连接，启动不依赖外部服务；
 * - 失败软降级：连接/调用失败返回空工具集并记录，不影响库内问答主链路；
 * - 失败后 60s 冷却重试。
 */
@Component
public class McpClientManager {

    private static final Logger log = LoggerFactory.getLogger(McpClientManager.class);
    private static final long RETRY_COOLDOWN_MS = 60_000;

    private final McpProperties props;
    private volatile McpToolProvider provider;
    private volatile long lastFailedAt = 0;

    public McpClientManager(McpProperties props) {
        this.props = props;
    }

    public ToolProviderResult provideTools(ToolProviderRequest request) {
        if (!props.enabled()) {
            return ToolProviderResult.builder().build();
        }
        try {
            ensureInitialized();
            McpToolProvider p = provider;
            if (p == null) {
                return ToolProviderResult.builder().build();
            }
            return p.provideTools(request);
        } catch (Exception e) {
            log.warn("MCP 工具获取失败（降级为仅本地工具）: {}", e.getMessage());
            return ToolProviderResult.builder().build();
        }
    }

    private synchronized void ensureInitialized() {
        if (provider != null) return;
        if (System.currentTimeMillis() - lastFailedAt < RETRY_COOLDOWN_MS) return;
        try {
            StreamableHttpMcpTransport transport = new StreamableHttpMcpTransport.Builder()
                    .url(props.url())
                    .timeout(Duration.ofSeconds(props.timeoutSeconds()))
                    .build();
            McpClient client = new DefaultMcpClient.Builder()
                    .key("qianyan-mcp")
                    .transport(transport)
                    .toolExecutionTimeout(Duration.ofSeconds(props.timeoutSeconds()))
                    .cacheToolList(true)
                    .build();
            provider = McpToolProvider.builder().mcpClients(client).build();
            log.info("MCP Server 已连接: {}", props.url());
        } catch (Exception e) {
            lastFailedAt = System.currentTimeMillis();
            log.warn("MCP Server 连接失败 {}（{}ms 后重试）: {}", props.url(), RETRY_COOLDOWN_MS, e.getMessage());
        }
    }
}