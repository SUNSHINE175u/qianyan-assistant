package com.qianyan.assistant.agent;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;

/**
 * 千言助手 Agent 接口（LangChain4j AiServices 声明式装配）。
 * 同步与流式两种形态；会话记忆按 sessionId 隔离（Redis 持久化）。
 */
public interface Assistant {

    String chat(@MemoryId String sessionId, @UserMessage String message);

    TokenStream chatStream(@MemoryId String sessionId, @UserMessage String message);
}