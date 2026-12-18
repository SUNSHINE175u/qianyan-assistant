package com.qianyan.assistant.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qianyan.assistant.config.QwenProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * qwen3-rerank 精排客户端（DashScope 原生 text-rerank 协议，非 OpenAI 兼容）。
 * 失败时抛出 {@link RerankException}，由检索管线降级为 RRF 排序直出。
 */
@Component
public class RerankClient {

    private static final Logger log = LoggerFactory.getLogger(RerankClient.class);

    private final RestClient restClient;
    private final QwenProperties.Rerank config;
    private final String apiKey;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RerankClient(QwenProperties props) {
        this.config = props.rerank();
        this.apiKey = props.apiKey();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(config.timeoutSeconds()));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 对候选文档精排。
     *
     * @return 与 documents 等长的相关性分数（0~1），顺序对齐输入下标
     */
    public double[] rerank(String query, List<String> documents) {
        if (documents.isEmpty()) {
            return new double[0];
        }
        Map<String, Object> body = Map.of(
                "model", config.model(),
                "input", Map.of("query", query, "documents", documents),
                "parameters", Map.of("return_documents", false, "top_n", documents.size()));
        try {
            String resp = restClient.post()
                    .uri(config.url())
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return parseScores(resp, documents.size());
        } catch (Exception e) {
            log.warn("qwen3-rerank 调用失败，检索管线将降级为 RRF 排序: {}", e.getMessage());
            throw new RerankException("rerank failed: " + e.getMessage(), e);
        }
    }

    private double[] parseScores(String resp, int size) throws Exception {
        JsonNode root = objectMapper.readTree(resp);
        JsonNode results = root.path("output").path("results");
        double[] scores = new double[size];
        if (!results.isArray()) {
            throw new RerankException("unexpected rerank response: " + resp, null);
        }
        for (JsonNode r : results) {
            int index = r.path("index").asInt(-1);
            if (index >= 0 && index < size) {
                scores[index] = r.path("relevance_score").asDouble(0.0);
            }
        }
        return scores;
    }

    /** 精排失败（超时/网络/协议异常），触发管线降级。 */
    public static class RerankException extends RuntimeException {
        public RerankException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}