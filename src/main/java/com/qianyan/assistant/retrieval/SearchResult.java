package com.qianyan.assistant.retrieval;

import java.util.List;

/** 检索结果 = 最终条目（≤ maxResults）+ 全链路 trace。 */
public record SearchResult(List<RetrievedChunk> chunks, SearchTrace trace) {

    public boolean isEmpty() {
        return chunks.isEmpty();
    }
}