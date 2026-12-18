package com.qianyan.assistant.agent.tool;

import com.qianyan.assistant.retrieval.RetrievalPipeline;
import com.qianyan.assistant.retrieval.RetrievedChunk;
import com.qianyan.assistant.retrieval.SearchResult;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * 知识检索工具：封装两阶段混合检索管线，供 Agent 调用。
 * 空结果时返回明确的“未覆盖”信号，配合系统提示词实现拒答。
 */
@Component
public class KnowledgeSearchTool {

    private final RetrievalPipeline pipeline;

    public KnowledgeSearchTool(RetrievalPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @Tool(name = "knowledge_search",
            description = "在技术知识库中检索与问题相关的文档内容。回答任何技术问题前必须先调用本工具获取依据。")
    public String knowledgeSearch(
            @P("检索查询，应为简洁明确的技术问题或关键词") String query) {
        SearchResult result = pipeline.search(query);
        if (result.isEmpty()) {
            return "知识库未覆盖该问题相关内容。请明确告知用户无法回答，不要编造答案。";
        }
        StringBuilder sb = new StringBuilder();
        int i = 1;
        for (RetrievedChunk c : result.chunks()) {
            sb.append("【来源 ").append(i++).append("】").append(c.titlePath()).append('\n')
                    .append(c.content()).append('\n')
                    .append("(chunk_id=").append(c.chunkId())
                    .append(", doc_id=").append(c.docId())
                    .append(", score=").append(String.format("%.3f", c.finalScore())).append(")\n\n");
        }
        sb.append("请仅依据以上来源回答，并在回答中标注引用的来源编号。");
        return sb.toString();
    }
}