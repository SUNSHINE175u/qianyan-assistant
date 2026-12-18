package com.qianyan.assistant.ingestion;

import java.util.List;

/** 入库结果。status: INGESTED / DUPLICATE_HASH / DUPLICATE_RETRIEVAL / DRY_RUN_PASS / ERROR */
public record IngestionResult(
        String status,
        Long docId,
        int chunkCount,
        String message,
        List<Long> duplicateChunkIds) {

    public static IngestionResult ingested(long docId, int chunkCount) {
        return new IngestionResult("INGESTED", docId, chunkCount,
                "入库成功：新增 " + chunkCount + " 条可检索内容", List.of());
    }

    public static IngestionResult duplicateHash(long docId) {
        return new IngestionResult("DUPLICATE_HASH", docId, 0,
                "内容已存在（哈希幂等命中），跳过入库", List.of());
    }

    public static IngestionResult duplicateRetrieval(List<Long> chunkIds) {
        return new IngestionResult("DUPLICATE_RETRIEVAL", null, 0,
                "线上检索查重命中高相似内容，跳过入库", chunkIds);
    }

    public static IngestionResult dryRunPass() {
        return new IngestionResult("DRY_RUN_PASS", null, 0, "查重通过，可以入库（dryRun 未写入）", List.of());
    }

    public static IngestionResult error(String message) {
        return new IngestionResult("ERROR", null, 0, message, List.of());
    }
}