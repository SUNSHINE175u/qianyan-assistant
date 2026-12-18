package com.qianyan.assistant.retrieval;

/**
 * 最终返回的检索结果条目。
 * rrfScore：双路排名融合分；rerankScore：qwen3-rerank 相关性分（降级时为 null）；
 * finalScore：排序依据（精排成功=rerankScore，降级=rrfScore）。
 */
public record RetrievedChunk(
        long chunkId,
        long docId,
        int chunkType,
        String titlePath,
        String content,
        double rrfScore,
        Double rerankScore,
        double finalScore) {
}