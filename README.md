# 千言 AI 智能助手（qianyan-assistant）

基于 **Java 17 + Spring Boot + LangChain4j** 的技术文档问答 Agent。
对应设计文档：`../千言AI智能助手-技术框架设计.md`。

## 能力一览

| 能力 | 实现 |
|---|---|
| 两阶段混合检索 | ParadeDB 同表双索引（pgvector HNSW + pg_search 中文 BM25），双路各 Top20 → RRF(k=60) → qwen3-rerank 精排 → 阈值 τ 筛选 → 最多 5 条 |
| 运行时增量入库 | kb-curator 技能驱动：线上管线查重 → QA 对整理（失败回退标题切分）→ 单事务双写 → 缓存版本失效 |
| Agent Skills | 启动仅加载 SKILL.md frontmatter 元数据，正文经 `read_skill` 工具按需读取（渐进式披露） |
| 工具调用 | 本地 `@Tool`：knowledge_search / knowledge_ingest / send_email / read_skill |
| MCP 联网搜索 | Streamable HTTP 接入外部 MCP Server，与本地工具聚合为统一 ToolProvider，失败软降级 |
| 自动化评测 | 评测集执行 Hit@1/Hit@5 + 负样本拒答率，导出 JSONL 给 Ragas 侧车算生成质量指标 |

## 目录结构

```
qianyan-assistant/
├── pom.xml
├── docker-compose.yml              # ParadeDB + Redis
├── skills/kb-curator/SKILL.md      # 入库技能（元数据 + 正文）
├── eval/
│   ├── dataset.jsonl               # 评测集（当前为示例，需扩充至 181 题并补 golden 标注）
│   ├── ragas_eval.py               # Ragas 侧车脚本
│   └── requirements.txt
└── src/main/java/com/qianyan/assistant/
    ├── web/          # ChatController(SSE) / KbController / SkillController / EvalController
    ├── agent/        # Assistant(AiServices) / AgentConfig / SystemPrompt
    │   ├── skill/    # SkillRegistry（元数据常驻、正文懒加载）
    │   └── tool/     # 4 个本地 @Tool + LocalToolProvider
    ├── retrieval/    # RetrievalPipeline / RrfFuser / RetrievalCache（问答/查重/评测共用）
    ├── ingestion/    # IngestionService / QaPairGenerator / MarkdownSectionSplitter
    ├── mcp/          # McpClientManager(Streamable HTTP) / AggregatedToolProvider
    ├── model/        # ModelConfig(Qwen) / EmbeddingService / RerankClient(qwen3-rerank)
    ├── repository/   # JdbcKbChunkRepository（双路 SQL）/ JdbcKbDocumentRepository
    ├── cache/        # RedisChatMemoryStore
    ├── eval/         # EvalService / EvalQuestion / EvalReport
    └── config/       # 配置属性 + 线程池
```

## 快速开始

### 1. 基础设施

```bash
docker compose up -d        # ParadeDB(5432) + Redis(6379)
```

> **端口冲突**：宿主机 5432 被占用（如预装 PostgreSQL）时，在 `.env` 写 `DB_PORT=15432`，
> 应用启动时同样设置 `DB_PORT=15432`。国内拉镜像失败可用显式前缀覆盖文件：
> `docker compose -f docker-compose.yml -f docker-compose.mirror.yml up -d`。

> 首次启动会自动执行 `src/main/resources/db/schema.sql`（建表 + 双索引，幂等）。
> **注意**：BM25 索引的中文分词器名（`chinese_compatible`）随 ParadeDB 版本变化，
> 若建索引报错，请按所装版本文档调整 `schema.sql` 中的 tokenizer。

### 2. 环境变量

| 变量 | 说明 |
|---|---|
| `DASHSCOPE_API_KEY` | 必填，Qwen Chat / Embedding / qwen3-rerank 共用 |
| `DB_HOST/DB_PORT/DB_NAME/DB_USER/DB_PASSWORD` | 默认 localhost:5432/qianyan/qianyan/qianyan |
| `REDIS_HOST/REDIS_PORT/REDIS_PASSWORD` | 默认 localhost:6379 无密码 |
| `MCP_SEARCH_URL` | 外部 MCP Server（Streamable HTTP），默认 http://localhost:3000/mcp |
| `SMTP_HOST/SMTP_PORT/SMTP_USER/SMTP_PASSWORD` | 邮件发送（可选） |

### 3. 运行

```bash
mvn spring-boot:run
# 本机沙箱环境若无法写 ~/.m2，可指定工作区内仓库：
# mvn spring-boot:run -Dmaven.repo.local=<项目内>/.m2repo
```

### 4. 调用示例

```bash
# 入库（管理侧，dryRun=true 仅查重预览）
curl -X POST localhost:8080/api/kb/ingest -H "Content-Type: application/json" \
  -d '{"title":"Spring Boot 自动配置","content":"# 自动配置\n...","dryRun":false}'

# 检索调试（返回双路召回 / RRF / 精排全链路 trace）
curl "localhost:8080/api/kb/search?query=自动配置原理"

# 流式问答（SSE：token / tool / done / error 事件）
curl -N -X POST localhost:8080/api/chat -H "Content-Type: application/json" \
  -d '{"sessionId":"s1","message":"Spring Boot 自动配置的原理是什么？"}'

# 技能清单
curl localhost:8080/api/skills

# 评测（异步；generate=true 同时生成答案供 Ragas；sidecar=true 自动拉起 Python 侧车）
curl -X POST "localhost:8080/api/eval/run?generate=true&sidecar=true"
curl localhost:8080/api/eval/report/{runId}
```

## 评测

- 检索指标（Hit@1 / Hit@5 / 负样本拒答率）由 Java 侧直接计算，报告在 `eval/runs/{runId}/report.json`；
- 生成质量指标（faithfulness / answer_relevancy / context_precision / context_recall）由
  `eval/ragas_eval.py` 侧车计算（`pip install -r eval/requirements.txt`，需配置 DashScope 兼容的
  `OPENAI_API_KEY` / `OPENAI_BASE_URL`）；
- 评测与线上问答**共用同一检索管线与参数**，且不走缓存；
- 基线目标：Hit@1 47%→69%，Hit@5 60%→80%，负样本拒答 15/15。

## 关键参数（application.yml）

| 参数 | 默认 | 说明 |
|---|---|---|
| `qianyan.retrieval.recall-top-k` | 20 | 双路各召回数 |
| `qianyan.retrieval.rrf-k` | 60 | RRF 常数 |
| `qianyan.retrieval.rerank-threshold` | 0.35 | 精排阈值 τ（拒答闸门，需在评测集上标定） |
| `qianyan.retrieval.max-results` | 5 | 最终返回上限 |
| `qianyan.ingestion.dup-threshold` | 0.55 | 查重阈值 τ_dup ≥ τ |
| `qianyan.agent.max-tool-loops` | 5 | 工具循环上限 |

## 当前状态与后续工作

已完成：工程骨架、双路检索管线、入库流程、Skills、本地工具 + MCP 聚合、SSE 问答、评测编排、16 个单元测试（全部通过）。

待办：
1. **评测集扩充**：`eval/dataset.jsonl` 目前仅 6 条示例，需构建完整 181 题（166 可答 + 15 负样本）并补 golden chunk/doc 标注；
2. **τ 阈值标定**：在评测集上扫描 τ ∈ {0.2~0.5}，取“拒答 15/15 前提下 Hit 最高”点；
3. **分词器验证**：按实际 ParadeDB 版本确认中文 tokenizer 与 `@@@` 查询行为；
4. **集成测试**：依赖 ParadeDB/Redis 的端到端测试（Testcontainers）；
5. **邮件白名单**：生产环境必须配置 `qianyan.mail.whitelist`。
