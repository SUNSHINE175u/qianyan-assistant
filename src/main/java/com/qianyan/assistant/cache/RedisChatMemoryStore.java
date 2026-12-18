package com.qianyan.assistant.cache;

import com.qianyan.assistant.config.AgentProperties;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Redis 会话记忆存储：LangChain4j ChatMemoryStore 实现。
 * 消息列表用官方 JSON 序列化器持久化，TTL 滑动续期。
 */
@Component
public class RedisChatMemoryStore implements ChatMemoryStore {

    private static final String KEY_PREFIX = "chat:mem:";

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisChatMemoryStore(StringRedisTemplate redis, AgentProperties props) {
        this.redis = redis;
        this.ttl = Duration.ofHours(props.memoryTtlHours());
    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        String json = redis.opsForValue().get(KEY_PREFIX + memoryId);
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return ChatMessageDeserializer.messagesFromJson(json);
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        redis.opsForValue().set(KEY_PREFIX + memoryId,
                ChatMessageSerializer.messagesToJson(messages), ttl);
    }

    @Override
    public void deleteMessages(Object memoryId) {
        redis.delete(KEY_PREFIX + memoryId);
    }
}