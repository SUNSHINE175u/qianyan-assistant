package com.qianyan.assistant.eval;

import java.util.List;
import java.util.Map;

/** 一轮评测的报告：配置快照 + 检索/拒答指标 + 逐题明细。 */
public record EvalReport(
        String runId,
        String finishedAt,
        Map<String, Object> config,
        int answerableCount,
        int negativeCount,
        double hit1Rate,
        double hit5Rate,
        int refusalCorrect,
        int refusalTotal,
        List<Detail> details) {

    public record Detail(
            String id,
            String question,
            String expected,
            boolean hit1,
            boolean hit5,
            boolean refused,
            String answer) {
    }
}