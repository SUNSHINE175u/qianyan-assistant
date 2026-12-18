package com.qianyan.assistant.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * ParadeDB 实现：同一张 kb_chunk 上的双路召回。
 * - 向量路：pgvector 余弦距离操作符 <=>，HNSW 索引加速；
 * - BM25 路：pg_search 的 @@@ 操作符 + paradedb.score() 取相关性分。
 */
@Repository
public class JdbcKbChunkRepository implements KbChunkRepository {

    private final JdbcTemplate jdbc;

    public JdbcKbChunkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static RowMapper<ChunkHit> mapper(String source) {
        return (rs, i) -> new ChunkHit(
                rs.getLong("id"),
                rs.getLong("doc_id"),
                rs.getInt("chunk_type"),
                rs.getString("title_path"),
                rs.getString("content"),
                rs.getDouble("score"));
    }

    @Override
    public List<ChunkHit> searchByVector(float[] queryEmbedding, int topK) {
        String vec = toVectorLiteral(queryEmbedding);
        // 1 - 余弦距离 = 余弦相似度；仅召回 active 文档
        String sql = """
                SELECT c.id, c.doc_id, c.chunk_type, c.title_path, c.content,
                       1 - (c.embedding <=> ?::vector) AS score
                FROM kb_chunk c
                JOIN kb_document d ON d.id = c.doc_id
                WHERE d.status = 0 AND c.embedding IS NOT NULL
                ORDER BY c.embedding <=> ?::vector
                LIMIT ?
                """;
        return jdbc.query(sql, mapper("vector"), vec, vec, topK);
    }

    @Override
    public List<ChunkHit> searchByBm25(String query, int topK) {
        String bm25Query = buildBm25Query(query);
        if (bm25Query == null) {
            return List.of();
        }
        String sql = """
                SELECT c.id, c.doc_id, c.chunk_type, c.title_path, c.content,
                       paradedb.score(c.id) AS score
                FROM kb_chunk c
                JOIN kb_document d ON d.id = c.doc_id
                WHERE d.status = 0 AND c @@@ ?
                ORDER BY score DESC
                LIMIT ?
                """;
        return jdbc.query(sql, mapper("bm25"), bm25Query, topK);
    }

    @Override
    public long insertChunk(long docId, int chunkType, String titlePath, String content,
                            float[] embedding, String metadataJson) {
        String sql = """
                INSERT INTO kb_chunk (doc_id, chunk_type, title_path, content, embedding, metadata)
                VALUES (?, ?, ?, ?, ?::vector, ?::jsonb)
                RETURNING id
                """;
        Long id = jdbc.queryForObject(sql, Long.class,
                docId, chunkType, titlePath, content, toVectorLiteral(embedding), metadataJson);
        return id == null ? -1 : id;
    }

    @Override
    public int softDeleteByDoc(long docId) {
        // chunk 不物理删除：检索 SQL 通过 JOIN kb_document.status 过滤
        return jdbc.update("UPDATE kb_chunk SET metadata = metadata || '{\"deleted\":true}'::jsonb WHERE doc_id = ?", docId);
    }

    /** float[] → pgvector 字面量 '[0.1,0.2,...]'。 */
    static String toVectorLiteral(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }

    /**
     * 构造 tantivy 查询串：按空白切词，每个词显式命中 title_path 与 content 两字段。
     * 词内引号/反斜杠剔除，避免查询语法注入；中文分词由索引侧 tokenizer 完成。
     */
    static String buildBm25Query(String query) {
        if (query == null || query.isBlank()) return null;
        String[] tokens = query.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String t : tokens) {
            String clean = t.replace("\"", "").replace("\\", "").trim();
            if (clean.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" OR ");
            sb.append("(title_path:\"").append(clean).append("\" OR content:\"").append(clean).append("\")");
        }
        return sb.length() == 0 ? null : sb.toString();
    }
}