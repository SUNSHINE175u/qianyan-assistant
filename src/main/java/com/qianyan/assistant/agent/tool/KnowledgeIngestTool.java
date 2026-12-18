package com.qianyan.assistant.agent.tool;

import com.qianyan.assistant.ingestion.IngestionResult;
import com.qianyan.assistant.ingestion.IngestionService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * 知识入库工具：kb-curator 技能的执行端。
 * Agent 应先读取 kb-curator 技能正文，按其规程调用本工具。
 */
@Component
public class KnowledgeIngestTool {

    private final IngestionService ingestionService;

    public KnowledgeIngestTool(IngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @Tool(name = "knowledge_ingest",
            description = "将新的技术内容入库到知识库。入库前会自动查重；内容会被整理为独立可读的问答对。仅在用户明确要求记住/入库知识时调用。")
    public String knowledgeIngest(
            @P("文档标题") String title,
            @P("要入库的完整内容") String content) {
        IngestionResult result = ingestionService.ingest(title, content, "chat", false);
        return switch (result.status()) {
            case "INGESTED" -> "入库成功（doc_id=" + result.docId() + "），新增 " + result.chunkCount()
                    + " 条可检索内容。请向用户确认入库完成。";
            case "DUPLICATE_HASH", "DUPLICATE_RETRIEVAL" -> "内容已存在，跳过入库。" + result.message()
                    + (result.duplicateChunkIds().isEmpty() ? "" : " 相似 chunk_id: " + result.duplicateChunkIds());
            default -> "入库未完成：" + result.message();
        };
    }
}