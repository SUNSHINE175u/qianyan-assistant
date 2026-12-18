package com.qianyan.assistant.agent;

import com.qianyan.assistant.cache.RedisChatMemoryStore;
import com.qianyan.assistant.config.AgentProperties;
import com.qianyan.assistant.mcp.AggregatedToolProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Agent 装配：
 * - ChatMemory：滑动窗口 + Redis 持久化，按 sessionId 隔离；
 * - ToolProvider：本地 @Tool + MCP 统一聚合；
 * - 工具循环上限：防止 搜索—入库—再搜索 死循环；
 * - 系统提示词：拒答护栏 + 技能元数据清单。
 */
@Configuration
public class AgentConfig {

    @Bean
    public Assistant assistant(ChatModel chatModel,
                               StreamingChatModel streamingChatModel,
                               RedisChatMemoryStore chatMemoryStore,
                               AggregatedToolProvider toolProvider,
                               SystemPrompt systemPrompt,
                               AgentProperties props) {
        return AiServices.builder(Assistant.class)
                .chatModel(chatModel)
                .streamingChatModel(streamingChatModel)
                .chatMemoryProvider(memoryId -> MessageWindowChatMemory.builder()
                        .id(memoryId)
                        .maxMessages(props.memoryWindow())
                        .chatMemoryStore(chatMemoryStore)
                        .build())
                .toolProvider(toolProvider)
                .systemMessageProvider(memoryId -> systemPrompt.build())
                .maxSequentialToolsInvocations(props.maxToolLoops())
                .build();
    }
}