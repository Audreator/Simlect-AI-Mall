# P1 执行提示词：需求1 文档知识库批量导入

## 角色

你是执行 AI-1，负责需求 1 的 Java 侧文档知识库导入。你只做本提示词范围内的开发，不要扩展需求，不要修改其他执行 AI 的归属文件。

## 开始前必读

1. 读取 `tasks/v1.0/T1_需求概括.md`，以其中第 3、4.1、5、6.1、7、8、9 节为准。
2. 读取当前代码：
   - `Simlect-backend/Simlect-search` 现有 `RagController`、`RagQuestionServiceImpl`、`RabbitMQRagListenerComponent`、`EsSearchComponent`、`application.yml`、`pom.xml`
   - `Simlect-backend/Simlect-common` 的 `RagDataTypeEnum`、`RabbitMQConfig`、`ReliableMessageSender`、`MqListenerHelper`
   - `Simlect-front/Simlect-admin/src/views/setting/Rag.vue`、`RagEdit.vue`、`src/utils/Request.js`、`src/utils/Api.js`
3. 不要调用 `audreator-req-fast` 技能；不要做需求分析，只执行本提示词。

## 工作区

- 分支：`feat/rag-doc-ingest`
- worktree：`D:\Simlect-AI-Mall-wt\p1-rag`
- 基线：`integration/base`（由集成方初始化）
- 如果 worktree 不存在，先报告协调者，不要自行初始化主仓库或改其他分支。

## 目标

在 `simlect-search` 内实现文档知识库：

- 支持 `.pdf`（文本型）、`.docx`、`.md`、`.txt` 批量上传。
- 异步解析、结构分片、token 重叠分片、向量化。
- 管理端可查看批次/文档/分片、重试、删除。
- 保留现有 FAQ 单条导入不变。

## 文件归属

允许修改/新增：

- `Simlect-backend/Simlect-search/**`
- `Simlect-backend/Simlect-common/src/main/java/com/simlect/entity/enums/RagDataTypeEnum.java`
- `Simlect-backend/Simlect-common/src/main/java/com/simlect/constants/RabbitMQConfig.java`
- `sql/21_rag_document.sql`
- `Simlect-front/Simlect-admin/src/views/setting/Rag*.vue`（可新增 `RagDocument*.vue`）
- `Simlect-front/Simlect-admin/src/utils/Api.js`（只加 RAG 文档相关条目）
- `Simlect-front/Simlect-admin/src/utils/Request.js`（仅在必须支持长上传超时时改）
- 对应测试文件、测试资源

禁止修改：

- `Simlect-backend/Simlect-agent/**`（Python 检索由 P4 负责）
- `Simlect-backend/Simlect-product/**`（品牌/RAG 商品元数据由 P3 负责）
- `Simlect-backend/Simlect-order/**`、`Simlect-user/**`
- `Simlect-front/Simlect-web/**`
- `RagQuestion*` 现有 FAQ 逻辑（可复用，不改行为）
- 其他执行 AI 的页面（商品/品牌页、客服记录页）

## 数据模型

新增 `sql/21_rag_document.sql`：

- `rag_import_batch`
  - `batch_id varchar(32) PK`
  - `total_files int`
  - `success_files int`
  - `failed_files int`
  - `status tinyint`（0 处理中、1 完成、2 部分失败、3 失败）
  - `created_by varchar(32)`
  - `create_time datetime`
  - `update_time datetime`
- `rag_document`
  - `doc_id varchar(32) PK`
  - `batch_id varchar(32)`
  - `title varchar(255)`
  - `file_name varchar(255)`
  - `file_path varchar(512)`
  - `file_type varchar(16)`
  - `file_size bigint`
  - `page_count int`
  - `checksum varchar(64)`
  - `status tinyint`（0 待解析、1 解析中、2 已分片、3 向量化中、4 完成、5 失败）
  - `chunk_count int`
  - `error_message varchar(1000)`
  - `created_by varchar(32)`
  - `create_time datetime`
  - `update_time datetime`
- `rag_document_chunk`
  - `chunk_id varchar(32) PK`
  - `doc_id varchar(32)`
  - `chunk_index int`
  - `heading_path varchar(500)`
  - `content mediumtext`
  - `token_count int`
  - `page_from int`
  - `page_to int`
  - `vector_status tinyint`（0 待向量化、1 向量化中、2 完成、3 失败）
  - `error_message varchar(1000)`
  - `create_time datetime`
  - `update_time datetime`
  - 唯一键 `(doc_id, chunk_index)`

索引：`batch_id/status`、`doc_id/chunk_index`、`vector_status`。

## 队列与枚举

- `RagDataTypeEnum` 增加 `KNOWLEDGE_CHUNK("knowledge_chunk", "知识库文档分片")`。
- `RabbitMQConfig` 增加：
  - `RAG_DOC_PARSE_QUEUE = "rag.document.parse.queue"`
  - `RAG_DOC_PARSE_DEAD_QUEUE = "rag.document.parse.dead.queue"`
  - `RAG_DOC_PARSE_KEY = "rag.document.parse"`
  - `RAG_DOC_PARSE_DEAD_KEY = "rag.document.parse.dead"`
  - `RAG_KNOWLEDGE_VECTOR_QUEUE = "rag.knowledge.vector.queue"`
  - `RAG_KNOWLEDGE_VECTOR_DEAD_QUEUE = "rag.knowledge.vector.dead.queue"`
  - `RAG_KNOWLEDGE_VECTOR_KEY = "rag.knowledge.vector"`
  - `RAG_KNOWLEDGE_VECTOR_DEAD_KEY = "rag.knowledge.vector.dead"`
- 使用 `rag.exchange`，durable queue + DLX/DLQ，和现有 RAG 队列隔离。
- 生产/消费必须带幂等键，复用 `ReliableMessageSender`、`MqListenerHelper`、`MqConsumeFailureRecorder` 的模式。

## 解析与分片

实现解析器接口 `DocumentParser`：

- `boolean supports(String ext)`
- `List<DocumentSection> parse(Path file)`

`DocumentSection` 字段：`headingPath`、`text`、`pageFrom`、`pageTo`。

实现：

- `MarkdownDocumentParser`：commonmark 解析标题层级。
- `DocxDocumentParser`：Apache POI XWPF，按 Heading 1-6 样式构建 headingPath；普通段落、表格按可读文本输出。
- `PdfDocumentParser`：PDFBox 先读书签/outline；没有书签时用字号/加粗启发式识别标题；再退化为页/段落。只处理文本型 PDF，扫描件返回明确错误“暂不支持扫描版 PDF”。
- `TextDocumentParser`：按空行/段落；可识别 Markdown 风格标题时复用 Markdown 解析。

依赖加入 `Simlect-search/pom.xml`：

- `org.apache.pdfbox:pdfbox`
- `org.apache.poi:poi-ooxml`
- `org.commonmark:commonmark`
- `com.knuddels:jtokkit`（Spring AI 已传递，显式声明版本）
- 不要引入 Tika 全家桶。

`StructureChunker`：

- 配置默认：`maxTokens=600`、`overlapTokens=80`、`minTokens=80`、`maxChunksPerDoc=2000`。
- 先按 section 输出；单 section 超过 `maxTokens` 时，按段落/句子聚合，再做 token 窗口。
- token 统计使用 jtokkit `cl100k_base`；窗口重叠 80 token。
- 每个 chunk 内容前缀 `headingPath`，便于检索上下文。
- 过小 chunk 尽量与同 section 相邻 chunk 合并，不跨 section。
- 记录 `pageFrom/pageTo`、`tokenCount`。

## 上传与异步流程

接口（search 服务，路径在 `/admin/rag/document/**`）：

- `POST /upload`：multipart 多文件；校验扩展名/大小/数量；保存到 `${PROJECT_FOLDER}/rag/{batchId}/{uuid}.{ext}`；插入批次/文档；事务提交后逐文档发解析 MQ；立即返回 `batchId` 和文档列表。
- `POST /loadBatches`
- `POST /loadDocs`
- `POST /getChunks`
- `POST /retry`：支持解析重试/向量化重试。
- `POST /delete`：删文档、分片、ES 向量。

文件校验：

- 扩展名：`.pdf`、`.docx`、`.md`、`.txt`。
- 单文件 ≤20MB；PDF ≤300 页；单批 ≤20 个文件。
- 文件名净化，禁止路径穿越；文件目录不可由用户指定。
- 同一 checksum 已存在时覆盖旧文档（先删旧分片/向量，再建新）。

解析消费者：

1. 更新 `rag_document.status=1`。
2. 解析 + 分片。
3. 批量插入 `rag_document_chunk`，更新 `chunk_count`、`status=2`。
4. 事务提交后，为每个 chunk 发 `rag.knowledge.vector.queue` 消息（chunkId/docId）。
5. 失败更新 `status=5` + `error_message`，NACK 到 DLQ/重试。

向量消费者：

1. 加载 chunk，`vector_status=1`。
2. 用现有 Spring AI `VectorStore.add` 批量写入（每批 ≤10，遵守模型限制）。
3. metadata：`dataType=knowledge_chunk`、`docId`、`chunkId`、`headingPath`、`sourceName`、`pageFrom`、`pageTo`、`tokenCount`。
4. 成功 `vector_status=2`，失败 `vector_status=3` + 错误，重试/DLQ。
5. 文档全部 chunk 完成后 `rag_document.status=4`。

## 管理端

在 `Rag.vue` 增加 Tab 或新页面：

- “FAQ 管理”（现有）
- “文档知识库”（新增）

文档知识库页：

- 多文件选择/拖拽上传；显示上传进度。
- 批次列表：批次号、文件数、成功/失败、状态、时间。
- 文档列表：文件名、类型、大小、页数、分片数、状态、错误。
- 操作：查看分片、重试、删除。
- 分片预览：chunkIndex、headingPath、tokenCount、页码、内容前 500 字。
- 失败提示要可读，不暴露内部堆栈。

`Api.js` 只加本需求条目；`Request.js` 如需支持大文件上传，增加可选 `timeout` 配置，不改变默认 10s 行为。

## 验收

- 上传 1 个 MD、1 个 DOCX、1 个文本 PDF、1 个 TXT，全部完成解析/分片/向量化。
- 分片有 headingPath、页码、tokenCount；长 section 有重叠。
- ES 中能按 `dataType=knowledge_chunk` 检索到。
- 删除文档后 DB 分片和 ES 文档都删除。
- 重传同 checksum 文件不会产生重复文档/向量。
- 扫描版 PDF 返回“暂不支持扫描版 PDF”，状态失败。
- 现有 FAQ 单条新增/删除/检索不受影响。

## 测试与命令

在 worktree 内执行：

```powershell
mvn -q -pl Simlect-common,Simlect-search -am test
mvn -q -pl Simlect-search -am package -DskipTests
```

前端：

```powershell
cd Simlect-front\Simlect-admin
npm run build
```

要求：

- 新增/修改代码零 warning。
- 测试覆盖解析器、分片、上传状态、删除、重试、MQ 消费。
- 不修改测试以外无关文件。

## Playwright 纯前端测试

共享脚手架已存在：`Simlect-front/Simlect-admin/playwright.config.ts`、`e2e/fixtures.ts`、`e2e/smoke.spec.ts`。不要修改这些共享文件、`package.json` 或 `test:e2e` 脚本。

新增 `Simlect-front/Simlect-admin/e2e/rag-document.spec.ts`：

- `mockAdminSession(page)` 后进入 RAG 文档知识库页。
- 用 `page.route` mock 上传、批次、文档、分片接口；不发真实请求。
- 用 `setInputFiles` 上传一个临时 `.md` 文件（测试内创建或 `Buffer`），断言上传后批次/文档出现。
- mock 文档状态从“解析中”到“完成”，断言状态/分片数/分片预览可见。
- mock 失败文档，断言错误提示和重试按钮可用。
- 不依赖 Java/MySQL/Redis/ES；纯前端。

运行：

```powershell
cd Simlect-front\Simlect-admin
npm run test:e2e -- e2e/rag-document.spec.ts
```

要求通过且无 pageerror。不要用 `**/api/**` 这种过宽路由，避免拦截 `/src/api` 模块。

## Git 与提交

- 只在本分支/worktree 提交。
- 提交信息写 UTF-8 无 BOM 文件，使用 `git commit -F <file>`；禁止 PowerShell 管道直接写中文提交信息。
- 不 push、不 force、不格式化全仓、不改 `.gitignore` 无关项。
- 提交前 `git status` 确认只包含归属文件。

## 完成报告

报告以下内容：

1. 变更文件清单。
2. 新增表/队列/枚举/接口。
3. 解析与分片参数、已知限制。
4. 测试命令与结果。
5. 是否有 warning；如有，逐条说明。
6. 需要集成方注意的契约点（metadata 字段、队列名、接口路径）。
