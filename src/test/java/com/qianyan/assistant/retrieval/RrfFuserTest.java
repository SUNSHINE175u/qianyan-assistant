package com.qianyan.assistant.retrieval;

import com.qianyan.assistant.repository.KbChunkRepository.ChunkHit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RrfFuserTest {

    private static ChunkHit hit(long id, double score) {
        return new ChunkHit(id, 1L, 0, "path", "content-" + id, score);
    }

    @Test
    void bothPathHitRanksHigher() {
        // chunk 2 在两路都排第 2；chunk 1 只在向量路排第 1
        List<ChunkHit> vector = List.of(hit(1, 0.9), hit(2, 0.8));
        List<ChunkHit> bm25 = List.of(hit(3, 12.0), hit(2, 10.0));
        List<RrfFuser.Fused> fused = RrfFuser.fuse(vector, bm25, 60);

        assertEquals(2L, fused.get(0).chunk().chunkId(), "双路共同命中应排第一");
        assertEquals(3, fused.size(), "按 chunk_id 去重");
    }

    @Test
    void scoreFormula() {
        List<RrfFuser.Fused> fused = RrfFuser.fuse(List.of(hit(1, 0.9)), List.of(hit(1, 5.0)), 60);
        double expected = 1.0 / 61 + 1.0 / 61;
        assertEquals(expected, fused.get(0).rrfScore(), 1e-9);
    }

    @Test
    void emptyInputs() {
        assertTrue(RrfFuser.fuse(List.of(), List.of(), 60).isEmpty());
    }

    @Test
    void singlePathDegradesGracefully() {
        List<RrfFuser.Fused> fused = RrfFuser.fuse(List.of(), List.of(hit(7, 3.0)), 60);
        assertEquals(1, fused.size());
        assertEquals(7L, fused.get(0).chunk().chunkId());
    }
}