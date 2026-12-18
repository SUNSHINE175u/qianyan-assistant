package com.qianyan.assistant.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class JdbcKbDocumentRepository implements KbDocumentRepository {

    private final JdbcTemplate jdbc;

    public JdbcKbDocumentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Long> findIdByContentHash(String contentHash) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM kb_document WHERE content_hash = ? AND status <> 2",
                Long.class, contentHash);
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.get(0));
    }

    @Override
    public long insertDocument(String title, String source, String contentHash, String filePath) {
        Long id = jdbc.queryForObject("""
                INSERT INTO kb_document (title, source, content_hash, file_path)
                VALUES (?, ?, ?, ?)
                RETURNING id
                """, Long.class, title, source, contentHash, filePath);
        return id == null ? -1 : id;
    }

    @Override
    public int softDeleteDocument(long docId) {
        return jdbc.update("UPDATE kb_document SET status = 2, updated_at = now() WHERE id = ?", docId);
    }

    @Override
    public Optional<DocumentRow> findById(long docId) {
        List<DocumentRow> rows = jdbc.query("""
                SELECT id, title, source, content_hash, file_path, status
                FROM kb_document WHERE id = ?
                """,
                (rs, i) -> new DocumentRow(rs.getLong("id"), rs.getString("title"),
                        rs.getString("source"), rs.getString("content_hash"),
                        rs.getString("file_path"), rs.getInt("status")),
                docId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }
}