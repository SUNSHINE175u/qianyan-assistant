package com.qianyan.assistant.repository;

import java.util.List;

/**
 * 检索主表 kb_chunk 的读写。
 * 关键：向量索引（pgvector HNSW）与中文 BM25 索引（pg_search）建在同一张表上，
 * 双路召回都命中此表，写入即可被检索，无需跨存储同步。
 */
public interface KbChunkRepository {

    /** 向量路召回：余弦相似度 Top K。 */
    List<ChunkHit> searchByVector(float[] queryEmbedding, int topK);

    /** BM25 路召回：中文全文检索 Top K。 */
    List<ChunkHit> searchByBm25(String query, int topK);

    /** 写入一个 chunk（content + embedding 同表），返回自增 id。 */
    long insertChunk(long docId, int chunkType, String titlePath, String content,
                     float[] embedding, String metadataJson);

    /** 按文档软删其全部 chunk（随文档状态过滤，无需物理删除）。 */
    int softDeleteByDoc(long docId);

    /** 单条召回命中。score 语义随召回路不同（向量=余弦相似度，BM25=tantivy 分）。 */
    record ChunkHit(long chunkId, long docId, int chunkType, String titlePath,
                    String content, double score) {
    }
}