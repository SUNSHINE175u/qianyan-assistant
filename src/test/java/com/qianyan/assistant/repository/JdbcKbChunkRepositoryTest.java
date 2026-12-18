package com.qianyan.assistant.repository;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcKbChunkRepositoryTest {

    @Test
    void vectorLiteralFormat() {
        assertEquals("[0.1,0.2,-0.3]", JdbcKbChunkRepository.toVectorLiteral(new float[]{0.1f, 0.2f, -0.3f}));
    }

    @Test
    void bm25QueryTargetsBothFields() {
        String q = JdbcKbChunkRepository.buildBm25Query("事务 隔离级别");
        assertTrue(q.contains("title_path:\"事务\""));
        assertTrue(q.contains("content:\"事务\""));
        assertTrue(q.contains(" OR "));
    }

    @Test
    void bm25QueryStripsInjectionChars() {
        String q = JdbcKbChunkRepository.buildBm25Query("abc\"def\\ghi");
        assertTrue(q.contains("abcdefghi"));
        assertTrue(!q.contains("\\\""));
    }

    @Test
    void blankQueryReturnsNull() {
        assertNull(JdbcKbChunkRepository.buildBm25Query("   "));
        assertNull(JdbcKbChunkRepository.buildBm25Query(null));
    }
}