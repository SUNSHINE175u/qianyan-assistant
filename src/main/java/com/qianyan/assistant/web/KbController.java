package com.qianyan.assistant.web;

import com.qianyan.assistant.ingestion.IngestionResult;
import com.qianyan.assistant.ingestion.IngestionService;
import com.qianyan.assistant.repository.KbDocumentRepository;
import com.qianyan.assistant.retrieval.RetrievalPipeline;
import com.qianyan.assistant.retrieval.SearchResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 知识库接口：
 * - /api/kb/search   检索调试（返回双路召回/RRF/精排全链路 trace）
 * - /api/kb/ingest   管理侧入库（与 Agent 入库共用 IngestionSvc，支持 dryRun 查重预览）
 * - /api/kb/documents/{id}  软删
 */
@RestController
@RequestMapping("/api/kb")
public class KbController {

    private final RetrievalPipeline pipeline;
    private final IngestionService ingestionService;
    private final KbDocumentRepository documentRepository;

    public KbController(RetrievalPipeline pipeline,
                        IngestionService ingestionService,
                        KbDocumentRepository documentRepository) {
        this.pipeline = pipeline;
        this.ingestionService = ingestionService;
        this.documentRepository = documentRepository;
    }

    @GetMapping("/search")
    public SearchResult search(@RequestParam String query,
                               @RequestParam(defaultValue = "false") boolean useCache) {
        return pipeline.search(query, useCache);
    }

    public record IngestRequest(String title, String content, Boolean dryRun) {
    }

    @PostMapping("/ingest")
    public IngestionResult ingest(@RequestBody IngestRequest request) {
        return ingestionService.ingest(request.title(), request.content(), "manual",
                Boolean.TRUE.equals(request.dryRun()));
    }

    @GetMapping("/documents/{id}")
    public ResponseEntity<KbDocumentRepository.DocumentRow> document(@PathVariable long id) {
        return documentRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/documents/{id}")
    public Map<String, Object> deleteDocument(@PathVariable long id) {
        int updated = documentRepository.softDeleteDocument(id);
        return Map.of("docId", id, "deleted", updated > 0);
    }
}