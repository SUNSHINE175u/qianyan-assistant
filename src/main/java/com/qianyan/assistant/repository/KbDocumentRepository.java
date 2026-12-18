package com.qianyan.assistant.repository;

import java.util.Optional;

/** 文档登记表 kb_document 的读写。 */
public interface KbDocumentRepository {

    /** 幂等键查询：规范化内容 SHA-256 是否已入库。 */
    Optional<Long> findIdByContentHash(String contentHash);

    /** 登记文档，返回自增 id。 */
    long insertDocument(String title, String source, String contentHash, String filePath);

    /** 软删文档（status=2），其 chunk 随 JOIN 过滤失效。 */
    int softDeleteDocument(long docId);

    /** 文档概要（列表接口用）。 */
    Optional<DocumentRow> findById(long docId);

    record DocumentRow(long id, String title, String source, String contentHash,
                       String filePath, int status) {
    }
}