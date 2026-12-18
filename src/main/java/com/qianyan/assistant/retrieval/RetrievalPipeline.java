package com.qianyan.assistant.retrieval;

import com.qianyan.assistant.config.RetrievalProperties;
import com.qianyan.assistant.model.EmbeddingService;
import com.qianyan.assistant.model.RerankClient;
import com.qianyan.assistant.repository.KbChunkRepository;
import com.qianyan.assistant.repository.KbChunkRepository.ChunkHit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 两阶段混合检索管线 —— 问答 / 入库查重 / 离线评测三方共用同一实现与参数。
 *
 * 阶段一：向量路 + 中文 BM25 路并行各召回 Top 20（同一张 kb_chunk 表）；
 *        RRF 按排名融合（k=60），按 chunk_id 去重。
 * 阶段二：qwen3-rerank 精排 → 阈值 τ 筛选 → 最多返回 5 条。
 *
 * 降级：精排失败 → RRF 排序直出；单路失败 → 另一路独立支撑；两路全失败 → 空结果（触发拒答）。
 */
@Service
public class RetrievalPipeline {

    private static final Logger log = LoggerFactory.getLogger(RetrievalPipeline.class);

    private final KbChunkRepository chunkRepository;
    private final EmbeddingService embeddingService;
    private final RerankClient rerankClient;
    private final RetrievalCache cache;
    private final RetrievalProperties props;
    private final ExecutorService executor;

    public RetrievalPipeline(KbChunkRepository chunkRepository,
                             EmbeddingService embeddingService,
                             RerankClient rerankClient,
                             RetrievalCache cache,
                             RetrievalProperties props,
                             @Qualifier("retrievalExecutor") ExecutorService retrievalExecutor) {
        this.chunkRepository = chunkRepository;
        this.embeddingService = embeddingService;
        this.rerankClient = rerankClient;
        this.cache = cache;
        this.props = props;
        this.executor = retrievalExecutor;
    }

    /** 问答入口：走缓存。 */
    public SearchResult search(String query) {
        return search(query, true);
    }

    /**
     * @param useCache 查重 / 评测场景建议 false，保证实时性
     */
    public SearchResult search(String query, boolean useCache) {
        String normalized = RetrievalCache.normalize(query);
        if (normalized.isEmpty()) {
            return emptyResult("blank query");
        }

        if (useCache) {
            List<RetrievedChunk> cached = cache.get(normalized);
            if (cached != null) {
                return new SearchResult(cached, new SearchTrace(-1, -1, -1, true, null,
                        props.rerankThreshold(), cached.size(), true));
            }
        }

        // ---- 阶段一：双路并行召回 ----
        CompletableFuture<List<ChunkHit>> vectorFuture = CompletableFuture.supplyAsync(() -> {
            float[] qv = embeddingService.embed(query);
            return chunkRepository.searchByVector(qv, props.recallTopK());
        }, executor);
        CompletableFuture<List<ChunkHit>> bm25Future = CompletableFuture.supplyAsync(
                () -> chunkRepository.searchByBm25(query, props.recallTopK()), executor);

        StringBuilder degraded = new StringBuilder();
        List<ChunkHit> vectorHits = collect(vectorFuture, "vector", degraded);
        List<ChunkHit> bm25Hits = collect(bm25Future, "bm25", degraded);

        if (vectorHits.isEmpty() && bm25Hits.isEmpty()) {
            return emptyResult(degraded.length() == 0 ? "no recall" : degraded.toString());
        }

        // ---- RRF 融合（按排名，去重） ----
        List<RrfFuser.Fused> fused = RrfFuser.fuse(vectorHits, bm25Hits, props.rrfK());
        List<RrfFuser.Fused> candidates = fused.size() > props.rerankCandidates()
                ? fused.subList(0, props.rerankCandidates())
                : fused;

        // ---- 阶段二：精排 → 阈值 → 截断 ----
        boolean rerankApplied = false;
        double[] rerankScores = null;
        try {
            List<String> docs = candidates.stream().map(f -> f.chunk().content()).toList();
            rerankScores = rerankClient.rerank(query, docs);
            rerankApplied = true;
        } catch (Exception e) {
            appendDegraded(degraded, "rerank failed: " + e.getMessage());
        }

        List<RetrievedChunk> results = new ArrayList<>();
        if (rerankApplied) {
            // 精排成功：按 rerank 分排序 + 阈值筛选（拒答第一道闸门）
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) order.add(i);
            final double[] scores = rerankScores;
            order.sort((a, b) -> Double.compare(scores[b], scores[a]));
            for (int i : order) {
                if (scores[i] < props.rerankThreshold()) continue;
                RrfFuser.Fused f = candidates.get(i);
                results.add(toResult(f, scores[i], scores[i]));
                if (results.size() >= props.maxResults()) break;
            }
        } else {
            // 降级：RRF 排序直出（无精排分，不做阈值过滤）
            for (RrfFuser.Fused f : candidates) {
                results.add(toResult(f, null, f.rrfScore()));
                if (results.size() >= props.maxResults()) break;
            }
        }

        SearchTrace trace = new SearchTrace(vectorHits.size(), bm25Hits.size(), fused.size(),
                rerankApplied, degraded.length() == 0 ? null : degraded.toString(),
                props.rerankThreshold(), results.size(), false);
        if (useCache && !results.isEmpty()) {
            cache.put(normalized, results);
        }
        return new SearchResult(results, trace);
    }

    private RetrievedChunk toResult(RrfFuser.Fused f, Double rerankScore, double finalScore) {
        ChunkHit c = f.chunk();
        return new RetrievedChunk(c.chunkId(), c.docId(), c.chunkType(), c.titlePath(),
                c.content(), f.rrfScore(), rerankScore, finalScore);
    }

    private List<ChunkHit> collect(CompletableFuture<List<ChunkHit>> future, String source,
                                   StringBuilder degraded) {
        try {
            return future.get(props.recallTimeoutMs(), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            future.cancel(true);
            appendDegraded(degraded, source + " recall failed: " + e.getMessage());
            log.warn("{} 路召回失败/超时: {}", source, e.getMessage());
            return List.of();
        }
    }

    private SearchResult emptyResult(String reason) {
        return new SearchResult(List.of(), new SearchTrace(0, 0, 0, false, reason,
                props.rerankThreshold(), 0, false));
    }

    private static void appendDegraded(StringBuilder sb, String msg) {
        if (sb.length() > 0) sb.append("; ");
        sb.append(msg);
    }
}
