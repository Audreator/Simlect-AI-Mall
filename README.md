# Simlect 单体版

这是 Simlect 的单体运行分支，分支名为 `monolith`。微服务版在 `master` 分支。

单体版把用户、商品、库存、购物车、订单、支付、优惠券、搜索和管理端合并到一个 Spring Boot 进程，默认端口 8080。Agent 和 MCP 仍然独立运行，分别使用 7050 和 7060 端口。整体适合 8G 内存的服务器，不依赖 Nacos、Sentinel、Seata。

## 能力概览

- 用户、商品、库存、购物车、订单、支付、优惠券、搜索、签到、通知和管理端在同一个进程内运行，对外接口路径与微服务版一致
- Agent 提供 9 个只读工具和 6 个写操作提案。读操作包括商品搜索、商品详情、订单、物流、评价、优惠券、地址和签到状态，写操作包括下单、退款、确认收货、评价、追评和签到
- 写操作由模型生成提案，用户在前端确认后交给单体执行，模型不直接改库
- 多子问题拆成最多 5 个只读子任务，独立任务并行，有依赖的任务按顺序执行，每个子问题单独回复
- 商品搜索使用 ES 关键词和向量召回，向量模型默认 text-embedding-v4
- 知识库文档按结构分片，标题计入 token 预算，分片上限 600 token
- 前端手机端和 PC 端共用一套代码，页面加载使用与真实结构一致的骨架屏占位

## 目录

- Simlect-backend/Simlect-monolith：单体启动模块
- Simlect-backend/Simlect-agent：Agent 和 MCP Server，Python 实现
- Simlect-backend 下的其他 Simlect-* 目录：原业务模块，单体直接依赖
- Simlect-front/Simlect-web：C 端
- Simlect-front/Simlect-admin：管理端
- sql/monolith：单库建表和迁移脚本
- deploy/monolith：中间件编排和 Nginx 示例
- deploy/start-monolith.ps1：Windows 一键启动脚本

## 环境要求

- JDK 17
- Maven 3.9 以上
- Docker，用于 MySQL、Redis、RabbitMQ、Elasticsearch
- Node.js，仅本地开发前端时需要
- 内存 8G 左右

## 端口

| 服务 | 端口 |
| --- | --- |
| 电商单体 | 8080 |
| Agent | 7050 |
| MCP | 7060 |
| C 端开发服务器 | 6001 |
| 管理端开发服务器 | 6002 |

## 中间件

```bash
docker compose -f deploy/monolith/docker-compose.yml up -d
```

编排包含 MySQL 8.3、Redis 7、RabbitMQ 3.13 和 Elasticsearch 9.2.1。ES 使用带 IK 分词的镜像 `simlect-elasticsearch:9.2.1-ik`，构建文件在 deploy/elasticsearch/Dockerfile。

MySQL 首次启动会自动执行 sql/monolith/00_simlect_all.sql，创建 simlect 库和表。

## 构建

```bash
cd Simlect-backend
mvn -pl Simlect-monolith -am package -DskipTests
```

产物是 Simlect-backend/Simlect-monolith/target/simlect-monolith.jar。各业务模块同时保留普通 jar，供单体依赖；微服务可执行包为 `*-exec.jar`。

## 启动

Windows 一键启动：

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy\start-monolith.ps1
```

同时启动前端：

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy\start-monolith.ps1 -StartFrontend
```

迁移旧库数据：

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy\start-monolith.ps1 -MigrateData
```

脚本会启动中间件、初始化数据库，然后启动单体、Agent 和 MCP。没有设置相关环境变量时，脚本会为本次运行生成随机的内部令牌和管理端密码，并在结束时打印管理端密码。需要固定值时，提前设置 `SIMLECT_INTERNAL_TOKEN` 和 `ADMIN_PASSWORD`。

Linux 手动启动：

```bash
docker compose -f deploy/monolith/docker-compose.yml up -d
java -Xms256m -Xmx1024m -jar Simlect-backend/Simlect-monolith/target/simlect-monolith.jar
```

Agent 和 MCP 需要单独启动：

```bash
cd Simlect-backend/Simlect-agent
.venv/bin/python -m uvicorn app.main:app --host 0.0.0.0 --port 7050
.venv/bin/python -m app.mcp_server
```

## 环境变量

密钥和账号信息通过环境变量传入，不要写进仓库。

### 单体

| 变量 | 说明 |
| --- | --- |
| LLM_API_KEY | 大模型 Key |
| LLM_BASE_URL | 大模型地址，默认 https://api.deepseek.com |
| LLM_MODEL | 对话模型，默认 deepseek-chat |
| EMBEDDING_API_KEY | 向量模型 Key，未设置时使用 LLM_API_KEY |
| EMBEDDING_BASE_URL | 向量服务地址，默认 https://dashscope.aliyuncs.com/compatible-mode |
| EMBEDDING_MODEL | 向量模型，默认 text-embedding-v4，维度固定 1024 |
| VECTOR_INDEX | 向量索引名，默认 simlect_vectorstore，需要和 Agent 的 ES_INDEX 一致 |
| SIMLECT_INTERNAL_TOKEN | 内部接口令牌，单体、Agent、MCP 必须一致 |
| ADMIN_ACCOUNT ADMIN_PASSWORD | 管理端账号和密码，生产环境必须设置强密码 |
| MYSQL_HOST MYSQL_PORT MYSQL_USER MYSQL_PASSWORD | 数据库连接 |
| REDIS_HOST REDIS_PORT REDIS_PASSWORD | Redis 连接 |
| RABBIT_HOST RABBIT_PORT RABBIT_USER RABBIT_PASSWORD | RabbitMQ 连接 |
| ES_URIS | Elasticsearch 地址 |
| SIMLECT_MONOLITH_ALLOWED_ORIGINS | 同源校验允许的 Host，逗号分隔，默认 127.0.0.1,localhost |
| SIMLECT_MONOLITH_WEB_AUTH | C 端登录校验开关，默认 true |
| ALIPAY_APPID ALIPAY_APP_PRIVATE_KEY | 支付宝配置，不配置时无法真实支付 |
| AMAP_KEY | 高德 Web 服务 Key，用于地址解析 |
| PROJECT_FOLDER | 上传文件目录 |
| RAG_DOC_CHUNK_MAX_TOKENS RAG_DOC_CHUNK_OVERLAP_TOKENS | 知识库分片上限和重叠 token，默认 600 和 80 |

### Agent

| 变量 | 说明 |
| --- | --- |
| LLM_API_KEY LLM_BASE_URL LLM_MODEL | Agent 默认模型 deepseek-flash，单体默认 deepseek-chat，建议显式设置成同一个值 |
| EMBEDDING_API_KEY EMBEDDING_BASE_URL EMBEDDING_MODEL | 默认地址 https://dashscope.aliyuncs.com/compatible-mode/v1，模型 text-embedding-v4 |
| SIMLECT_INTERNAL_TOKEN | 必须和单体一致，未设置或仍是示例值时 Agent 拒绝启动 |
| INTERNAL_READ_BACKEND | http 表示走单体内部接口，db 表示直连 simlect 库，服务器部署用 db，本地默认 http |
| MYSQL_HOST MYSQL_PORT MYSQL_USER MYSQL_PASSWORD MYSQL_DATABASE | db 模式使用，单体库名填 simlect |
| REDIS_HOST REDIS_PORT REDIS_DB | 会话、缓存和待确认提案 |
| ES_HOSTS ES_INDEX | 默认 http://localhost:9200 和 simlect_vectorstore，ES_INDEX 和 VECTOR_INDEX 必须一致 |
| RABBITMQ_URL | 和单体中间件一致，例如 amqp://simlect:simlect@localhost:5672/ |
| JAVA_WEB_URL | http 模式下的单体地址，默认 http://localhost:8080 |
| MCP_SERVER_URL | MCP 地址，默认 http://127.0.0.1:7060 |
| AI_CHAT_LIMIT RAG_TOP_K RAG_SCORE_THRESHOLD | 对话轮次限制和检索参数，默认 200、15、0.5 |

## 数据库

- 建表：sql/monolith/00_simlect_all.sql
- 从微服务库迁移：sql/monolith/10_migrate_from_microservices.sql
- 从早期 eshop 库迁移：sql/monolith/11_migrate_from_eshop.sql

单体只连 simlect 一个库。

## Nginx

示例配置在 deploy/monolith/nginx.simlect-monolith.conf.example。

- /api/ 和 /admin-api/ 转发到 8080
- /api/agent/ 和 /ws 转发到 7050
- /admin/ 指向管理端静态文件目录
- MCP 的 7060 端口只在内网使用

## Agent

Agent 是独立的 Python 进程，默认监听 7050，同时提供 HTTP 和 WebSocket。MCP 工具进程默认监听 7060，只绑定 127.0.0.1，请求需要带 X-Internal-Token，GET /health 不需要令牌。

单体版支持两种读取方式，由 INTERNAL_READ_BACKEND 控制。http 模式经单体的 /internal 接口读取，本地默认；db 模式直连 simlect 库，服务器部署使用，可以减少一次 HTTP 转发。写操作始终由 Agent 生成提案，用户确认后交给单体执行。

多子问题最多拆成 5 个只读子任务，独立任务并行，有依赖的任务按顺序执行，每个子问题独立回复。写操作类子问题只给操作说明，不执行工具，也不会覆盖其他子问题的结果。评价类问题会明确说明可以生成评价确认卡，同时保留 App 内评价入口。

知识库文档按结构分片，标题前缀计入 token 预算，分片上限 600 token，重叠 80 token。参数可以通过 RAG_DOC_ 开头的变量调整。向量模型默认 text-embedding-v4，更换模型后需要全量重建存量向量，否则新旧向量不能互相比较。

## 前端

C 端手机端和 PC 端共用一套代码，通过设备类型或 view 参数切换布局。页面加载使用与真实内容结构一致的骨架屏占位，避免数据返回后页面跳动。

首页搜索热词只使用搜索接口返回的数据，接口为空时不显示热词行。搜索框左侧的分类筛选来自商品分类接口。生产构建在 Simlect-web 目录执行 npm run build，产物在 dist，PWA 资源和 Service Worker 会一起生成。

## 和微服务版的区别

- 不需要 Nacos、Sentinel、Seata
- 业务代码在同一个 JVM 内调用，接口路径和鉴权方式保持不变
- 原网关的路径重写、跨域校验和登录校验由单体过滤器完成
- Agent 和 MCP 仍是独立进程。读操作可以走单体内部接口，也可以直连 simlect 库，写操作始终由单体执行
- 10 个业务库合并为 1 个 simlect 库，Agent 的会话和消息表也在 simlect 库

## 验证

启动后可以访问：

- http://127.0.0.1:8080/actuator/health
- http://127.0.0.1:7050/health
- http://127.0.0.1:7060/health

## 测试

Java 测试在 Simlect-backend 目录执行 mvn test。Agent 测试在 Simlect-backend/Simlect-agent 目录执行 pytest。前端在 Simlect-web 目录执行 npm run build 做类型检查和构建校验，管理端在 Simlect-admin 目录执行 npm run build。

## 开发说明

单体版复用原微服务的业务模块，没有复制业务代码。修改业务逻辑时，微服务和单体共用同一批模块代码。单体相关的改动集中在 Simlect-monolith 模块、deploy/monolith 和 sql/monolith。
