package com.qianyan.assistant.retrieval;

/** 检索全链路 trace：调试接口与评测归因用。 */
public record SearchTrace(
        int vectorRecall,
        int bm25Recall,
        int fusedCount,
        boolean rerankApplied,
        String degradedReason,
        double threshold,
        int returnedCount,
        boolean fromCache) {
}