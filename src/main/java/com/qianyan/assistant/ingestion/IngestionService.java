package com.qianyan.assistant.ingestion;

import com.qianyan.assistant.config.IngestionProperties;
import com.qianyan.assistant.model.EmbeddingService;
import com.qianyan.assistant.retrieval.RetrievalCache;
import com.qianyan.assistant.retrieval.RetrievalPipeline;
import com.qianyan.assistant.retrieval.SearchResult;
import com.qianyan.assistant.repository.KbChunkRepository;
import com.qianyan.assistant.repository.KbDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * 运行时增量入库（kb-curator 技能的执行端）。
 *
 * 流程：规范化 → 哈希幂等 → 线上检索查重 → QA 对整理（失败回退标题切分）
 *      → 向量化 → 单事务写 document+chunks → Markdown 落盘（失败补偿）→ 缓存失效。
 *
 * 一致性：检索只依赖 DB；DB 提交后即可被命中（HNSW 增量插入），满足“不重启增量入库”。
 * 文件写失败不影响问答正确性，记录补偿日志。
 */
@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);
    private static final String IDEM_PREFIX = "ing:idem:";

    private final KbDocumentRepository documentRepository;
    private final KbChunkRepository chunkRepository;
    private final RetrievalPipeline retrievalPipeline;
    private final QaPairGenerator qaPairGenerator;
    private final EmbeddingService embeddingService;
    private final RetrievalCache retrievalCache;
    private final IngestionProperties props;
    private final TransactionTemplate transactionTemplate;
    private final StringRedisTemplate redis;

    public IngestionService(KbDocumentRepository documentRepository,
                            KbChunkRepository chunkRepository,
                            RetrievalPipeline retrievalPipeline,
                            QaPairGenerator qaPairGenerator,
                            EmbeddingService embeddingService,
                            RetrievalCache retrievalCache,
                            IngestionProperties props,
                            TransactionTemplate transactionTemplate,
                            StringRedisTemplate redis) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.retrievalPipeline = retrievalPipeline;
        this.qaPairGenerator = qaPairGenerator;
        this.embeddingService = embeddingService;
        this.retrievalCache = retrievalCache;
        this.props = props;
        this.transactionTemplate = transactionTemplate;
        this.redis = redis;
    }

    public IngestionResult ingest(String title, String content, String source, boolean dryRun) {
        if (title == null || title.isBlank() || content == null || content.isBlank()) {
            return IngestionResult.error("标题与内容不能为空");
        }
        String normalizedTitle = title.trim();
        String normalizedContent = normalize(content);
        String hash = sha256(normalizedTitle + "\n" + normalizedContent);

        // 1) 哈希幂等（DB 唯一键为准）
        var existing = documentRepository.findIdByContentHash(hash);
        if (existing.isPresent()) {
            return IngestionResult.duplicateHash(existing.get());
        }

        // 2) 并发幂等占位（防同一内容并发入库）
        Boolean locked = redis.opsForValue().setIfAbsent(IDEM_PREFIX + hash, "1", Duration.ofHours(24));
        if (Boolean.FALSE.equals(locked)) {
            return IngestionResult.error("相同内容正在入库中，请稍后重试");
        }

        try {
            // 3) 查重：复用线上检索管线（同参数），实时不走缓存
            String probe = normalizedTitle + " " + normalizedContent.substring(0, Math.min(200, normalizedContent.length()));
            SearchResult dupCheck = retrievalPipeline.search(probe, false);
            List<Long> dupIds = dupCheck.chunks().stream()
                    .filter(c -> c.rerankScore() != null && c.rerankScore() >= props.dupThreshold())
                    .map(c -> c.chunkId())
                    .toList();
            if (!dupIds.isEmpty()) {
                return IngestionResult.duplicateRetrieval(dupIds);
            }
            if (dryRun) {
                return IngestionResult.dryRunPass();
            }

            // 4) 整理为独立可读的 QA 对；失败回退标题切分
            List<ChunkDraft> drafts = buildDrafts(normalizedTitle, normalizedContent);
            if (drafts.isEmpty()) {
                return IngestionResult.error("内容整理后为空，未入库");
            }

            // 5) 批量向量化
            List<float[]> vectors = embeddingService.embedBatch(drafts.stream().map(ChunkDraft::text).toList());

            // 6) 单事务写 DB（document + chunks，双索引随写入自动更新）
            Long docId = transactionTemplate.execute(status -> {
                long id = documentRepository.insertDocument(normalizedTitle, source, hash, null);
                for (int i = 0; i < drafts.size(); i++) {
                    ChunkDraft d = drafts.get(i);
                    chunkRepository.insertChunk(id, d.chunkType(), d.titlePath(), d.text(),
                            vectors.get(i), d.metadataJson());
                }
                return id;
            });
            if (docId == null) {
                return IngestionResult.error("入库事务失败");
            }

            // 7) Markdown 原文落盘（DB 之后；失败仅补偿，不影响检索）
            writeMarkdownFile(docId, normalizedTitle, normalizedContent);

            // 8) 缓存失效 + 审计
            retrievalCache.bumpVersion();
            log.info("入库审计 docId={} title={} chunks={} hash={} source={}",
                    docId, normalizedTitle, drafts.size(), hash, source);
            return IngestionResult.ingested(docId, drafts.size());
        } catch (Exception e) {
            log.error("入库失败 title={}", normalizedTitle, e);
            redis.delete(IDEM_PREFIX + hash); // 释放占位，允许重试
            return IngestionResult.error("入库失败: " + e.getMessage());
        }
    }

    private List<ChunkDraft> buildDrafts(String title, String content) {
        List<ChunkDraft> drafts = new ArrayList<>();
        List<QaPairGenerator.QaPair> pairs = qaPairGenerator.generate(title, content, props.qaMaxPairs());
        if (!pairs.isEmpty()) {
            for (QaPairGenerator.QaPair p : pairs) {
                String text = "问：" + p.question() + "\n答：" + p.answer();
                String meta = "{\"kind\":\"qa\",\"question\":" + jsonString(p.question()) + "}";
                drafts.add(new ChunkDraft(1, title, text, meta));
            }
            return drafts;
        }
        // 回退：标题切分
        for (MarkdownSectionSplitter.Section s : MarkdownSectionSplitter.split(
                content, title, props.chunkMinChars(), props.chunkMaxChars())) {
            drafts.add(new ChunkDraft(0, s.titlePath(), s.content(), "{\"kind\":\"section\"}"));
        }
        return drafts;
    }

    private void writeMarkdownFile(long docId, String title, String content) {
        try {
            Path dir = Path.of(props.docStorageDir());
            Files.createDirectories(dir);
            Path file = dir.resolve(docId + ".md");
            Files.writeString(file, "# " + title + "\n\n" + content, StandardCharsets.UTF_8);
        } catch (Exception e) {
            // 补偿：检索不依赖文件，记录待重试
            log.error("Markdown 落盘失败（待补偿重试）docId={}: {}", docId, e.getMessage());
        }
    }

    private record ChunkDraft(int chunkType, String titlePath, String text, String metadataJson) {
    }

    static String normalize(String content) {
        return content.replace("\r\n", "\n").trim();
    }

    static String jsonString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "") + "\"";
    }

    static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
