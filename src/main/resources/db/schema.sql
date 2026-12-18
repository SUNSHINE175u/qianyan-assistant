-- ============================================================
-- 千言 AI 智能助手 · ParadeDB 初始化脚本（幂等）
-- 依赖扩展：pgvector（向量索引）+ pg_search（中文 BM25 索引）
-- 设计要点：kb_chunk 单表双索引，写入即可被两路检索，无需重建。
-- ============================================================

CREATE EXTENSION IF NOT EXISTS vector;      -- pgvector
CREATE EXTENSION IF NOT EXISTS pg_search;   -- ParadeDB BM25

-- ---------- 文档登记表 ----------
CREATE TABLE IF NOT EXISTS kb_document (
    id            BIGSERIAL PRIMARY KEY,
    title         TEXT        NOT NULL,
    source        TEXT        NOT NULL DEFAULT 'manual',   -- manual / chat / url
    content_hash  CHAR(64)    NOT NULL,                    -- 规范化内容 SHA-256，幂等键
    file_path     TEXT,                                    -- Markdown 原文落盘路径
    status        SMALLINT    NOT NULL DEFAULT 0,          -- 0=active 1=merged 2=deleted(软删)
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_kb_document_hash ON kb_document (content_hash);

-- ---------- 检索主表：同表双索引 ----------
CREATE TABLE IF NOT EXISTS kb_chunk (
    id          BIGSERIAL PRIMARY KEY,
    doc_id      BIGINT      NOT NULL REFERENCES kb_document (id),
    chunk_type  SMALLINT    NOT NULL DEFAULT 0,            -- 0=section(标题切分块) 1=qa(问答对)
    title_path  TEXT        NOT NULL DEFAULT '',           -- 标题路径，BM25 加权字段
    content     TEXT        NOT NULL,                      -- qa 类型为“问+答”拼接
    embedding   vector(1024),                              -- 维度与 text-embedding-v4 对齐
    metadata    JSONB       NOT NULL DEFAULT '{}'::jsonb,  -- 来源/版本/QA 问题原文等
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_kb_chunk_doc ON kb_chunk (doc_id);

-- 向量索引：HNSW + 余弦（pgvector）
CREATE INDEX IF NOT EXISTS idx_kb_chunk_embedding
    ON kb_chunk USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

-- 中文 BM25 索引（pg_search / tantivy）
-- 注意：分词器名称随 ParadeDB 版本变化（chinese_compatible / chinese_lindera 等），
-- 若建索引报错，请按所装 ParadeDB 版本文档调整 tokenizer 名称。
CREATE INDEX IF NOT EXISTS idx_kb_chunk_bm25
    ON kb_chunk USING bm25 (id, title_path, content)
    WITH (
        key_field = 'id',
        text_fields = '{
            "title_path": {"tokenizer": {"type": "chinese_compatible"}, "record": "position"},
            "content":    {"tokenizer": {"type": "chinese_compatible"}, "record": "position"}
        }'
    );