package com.qianyan.assistant.retrieval;

import com.qianyan.assistant.repository.KbChunkRepository.ChunkHit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RRF（Reciprocal Rank Fusion）按排名融合双路召回。
 * score(d) = Σ 1 / (k + rank_i(d))，rank 从 1 起。
 * 只依赖排名、不依赖原始分数量纲，无需调权重；两路共同命中的 chunk 自然靠前。
 */
public final class RrfFuser {

    private RrfFuser() {
    }

    /** 融合候选：chunk  payload + 累计 RRF 分。 */
    public record Fused(ChunkHit chunk, double rrfScore) {
    }

    public static List<Fused> fuse(List<ChunkHit> vectorHits, List<ChunkHit> bm25Hits, int k) {
        Map<Long, Double> scores = new HashMap<>();
        Map<Long, ChunkHit> payloads = new HashMap<>();
        accumulate(vectorHits, k, scores, payloads);
        accumulate(bm25Hits, k, scores, payloads);

        List<Fused> fused = new ArrayList<>(scores.size());
        for (Map.Entry<Long, Double> e : scores.entrySet()) {
            fused.add(new Fused(payloads.get(e.getKey()), e.getValue()));
        }
        fused.sort(Comparator.comparingDouble(Fused::rrfScore).reversed());
        return fused;
    }

    private static void accumulate(List<ChunkHit> hits, int k,
                                   Map<Long, Double> scores, Map<Long, ChunkHit> payloads) {
        for (int i = 0; i < hits.size(); i++) {
            ChunkHit hit = hits.get(i);
            int rank = i + 1;
            scores.merge(hit.chunkId(), 1.0 / (k + rank), Double::sum);
            payloads.putIfAbsent(hit.chunkId(), hit);
        }
    }
}