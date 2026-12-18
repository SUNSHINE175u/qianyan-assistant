package com.qianyan.assistant.retrieval;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qianyan.assistant.config.RetrievalProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * 检索结果缓存（Redis）。
 * 键 = ret:cache:{queryHash}:{pipelineVersion}；入库后 bumpVersion() 使旧缓存整体失效，
 * 避免逐键删除。缓存只存最终 Top N 结果，不存中间 trace。
 */
@Component
public class RetrievalCache {

    private static final Logger log = LoggerFactory.getLogger(RetrievalCache.class);
    private static final String VERSION_KEY = "ret:ver";
    private static final String CACHE_PREFIX = "ret:cache:";

    private final StringRedisTemplate redis;
    private final RetrievalProperties props;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RetrievalCache(StringRedisTemplate redis, RetrievalProperties props) {
        this.redis = redis;
        this.props = props;
    }

    public List<RetrievedChunk> get(String normalizedQuery) {
        try {
            String json = redis.opsForValue().get(key(normalizedQuery));
            if (json == null) return null;
            return objectMapper.readValue(json, new TypeReference<List<RetrievedChunk>>() {
            });
        } catch (Exception e) {
            log.debug("检索缓存读取失败（忽略，走实时检索）: {}", e.getMessage());
            return null;
        }
    }

    public void put(String normalizedQuery, List<RetrievedChunk> chunks) {
        try {
            String json = objectMapper.writeValueAsString(chunks);
            redis.opsForValue().set(key(normalizedQuery), json,
                    Duration.ofSeconds(props.cacheTtlSeconds()));
        } catch (Exception e) {
            log.debug("检索缓存写入失败（忽略）: {}", e.getMessage());
        }
    }

    /** 入库成功后调用：全局版本号 +1，旧版本缓存自然失效。 */
    public void bumpVersion() {
        try {
            redis.opsForValue().increment(VERSION_KEY);
        } catch (Exception e) {
            log.warn("检索缓存版本号更新失败: {}", e.getMessage());
        }
    }

    private String key(String normalizedQuery) {
        String version = redis.opsForValue().get(VERSION_KEY);
        return CACHE_PREFIX + EmbeddingHash.sha256(normalizedQuery) + ":" + (version == null ? "0" : version);
    }

    /** 查询规范化：去首尾空白、小写、连续空白折叠。 */
    public static String normalize(String query) {
        return query == null ? "" : query.trim().toLowerCase().replaceAll("\\s+", " ");
    }

    /** 独立哈希工具（避免与 EmbeddingService 循环依赖）。 */
    static final class EmbeddingHash {
        static String sha256(String text) {
            try {
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                return java.util.HexFormat.of().formatHex(
                        md.digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
}