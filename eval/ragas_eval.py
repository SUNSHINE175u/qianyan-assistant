#!/usr/bin/env python3
"""Ragas 评测侧车。

输入: Java 主服务导出的 export.jsonl（question/contexts/answer/ground_truth/expected/refused/hit1/hit5）
输出: metrics.json

- 检索指标（Hit@1/Hit@5）与负样本拒答率由 Java 侧已算好，这里汇总复核；
- 生成质量指标（faithfulness / answer_relevancy / context_precision / context_recall）
  依赖 ragas，未安装时自动跳过（pip install -r requirements.txt）。

用法: python ragas_eval.py <export.jsonl> <metrics.json> [--ragas]
"""
import json
import sys


def load_rows(path):
    rows = []
    with open(path, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def retrieval_metrics(rows):
    answerable = [r for r in rows if r.get("expected") != "refuse"]
    negatives = [r for r in rows if r.get("expected") == "refuse"]
    n = len(answerable)
    return {
        "answerable_count": n,
        "negative_count": len(negatives),
        "hit_at_1": sum(1 for r in answerable if r.get("hit1")) / n if n else 0.0,
        "hit_at_5": sum(1 for r in answerable if r.get("hit5")) / n if n else 0.0,
        "refusal_correct": sum(1 for r in negatives if r.get("refused")),
        "refusal_total": len(negatives),
    }


def ragas_metrics(rows):
    """可选：调用 ragas 计算生成质量指标。需要配置 OPENAI_API_KEY / OPENAI_BASE_URL（DashScope 兼容）。"""
    try:
        from datasets import Dataset
        from ragas import evaluate
        from ragas.metrics import faithfulness, answer_relevancy, context_precision, context_recall
    except ImportError:
        return {"skipped": "ragas/datasets 未安装，跳过生成质量指标"}

    samples = [r for r in rows if r.get("expected") != "refuse" and r.get("answer")]
    if not samples:
        return {"skipped": "无可评测的生成样本"}
    data = {
        "question": [r["question"] for r in samples],
        "contexts": [r.get("contexts") or [] for r in samples],
        "answer": [r["answer"] for r in samples],
        "ground_truth": [r.get("ground_truth") or "" for r in samples],
    }
    result = evaluate(Dataset.from_dict(data),
                      metrics=[faithfulness, answer_relevancy, context_precision, context_recall])
    return dict(result)


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(1)
    export_path, out_path = sys.argv[1], sys.argv[2]
    rows = load_rows(export_path)
    metrics = {"retrieval": retrieval_metrics(rows)}
    if "--ragas" in sys.argv:
        metrics["ragas"] = ragas_metrics(rows)
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(metrics, f, ensure_ascii=False, indent=2, default=str)
    print(json.dumps(metrics, ensure_ascii=False, indent=2, default=str))


if __name__ == "__main__":
    main()