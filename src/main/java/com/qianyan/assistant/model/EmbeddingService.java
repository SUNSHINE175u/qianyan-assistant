package com.qianyan.assistant.model;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * 向量化服务：封装 EmbeddingModel，并对单文本查询向量做 Redis 缓存。
 * 批量入库向量化不走缓存（一次性文本，缓存收益低）。
 */
@Service
public class EmbeddingService {

    private static final String KEY_PREFIX = "emb:cache:";
    private static final Duration TTL = Duration.ofDays(7);

    private final EmbeddingModel embeddingModel;
    private final StringRedisTemplate redis;

    public EmbeddingService(EmbeddingModel embeddingModel, StringRedisTemplate redis) {
        this.embeddingModel = embeddingModel;
        this.redis = redis;
    }

    /** 单文本向量化（查询侧），带缓存。 */
    public float[] embed(String text) {
        String key = KEY_PREFIX + sha256(text);
        String cached = redis.opsForValue().get(key);
        if (cached != null) {
            return parseVector(cached);
        }
        float[] vector = embeddingModel.embed(text).content().vector();
        redis.opsForValue().set(key, toLiteral(vector), TTL);
        return vector;
    }

    /** 批量向量化（入库侧），不缓存。 */
    public List<float[]> embedBatch(List<String> texts) {
        List<TextSegment> segments = texts.stream().map(TextSegment::from).toList();
        List<Embedding> embeddings = embeddingModel.embedAll(segments).content();
        List<float[]> result = new ArrayList<>(embeddings.size());
        for (Embedding e : embeddings) {
            result.add(e.vector());
        }
        return result;
    }

    static String toLiteral(float[] v) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        return sb.toString();
    }

    static float[] parseVector(String s) {
        String[] parts = s.split(",");
        float[] v = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            v[i] = Float.parseFloat(parts[i]);
        }
        return v;
    }

    static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}