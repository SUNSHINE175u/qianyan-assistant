package com.qianyan.assistant.eval;

import java.util.List;

/**
 * 评测集题目（JSONL，snake_case 字段）。
 * expected: answer=可答题 / refuse=负样本（库外问题，应拒答）。
 * golden 标注：优先 chunk 级，其次 doc 级。
 */
public record EvalQuestion(
        String id,
        String question,
        List<Long> goldenChunkIds,
        List<Long> goldenDocIds,
        String expected,
        String groundTruth) {

    public boolean isNegative() {
        return "refuse".equalsIgnoreCase(expected);
    }

    public List<Long> chunkIds() {
        return goldenChunkIds == null ? List.of() : goldenChunkIds;
    }

    public List<Long> docIds() {
        return goldenDocIds == null ? List.of() : goldenDocIds;
    }
}