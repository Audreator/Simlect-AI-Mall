# Simlect 单体版

这是 Simlect 的单体运行分支，分支名为 `monolith/standalone`。微服务版在 `main` 和 `master` 分支。

单体版把用户、商品、库存、购物车、订单、支付、优惠券、搜索和管理端合并到一个 Spring Boot 进程，默认端口 8080。Agent 和 MCP 仍然独立运行，分别使用 7050 和 7060 端口。整体适合 8G 内存的服务器，不依赖 Nacos、Sentinel、Seata。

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

| 变量 | 说明 |
| --- | --- |
| LLM_API_KEY | 大模型 Key |
| LLM_BASE_URL | 大模型地址，默认 https://api.deepseek.com |
| LLM_MODEL | 对话模型，默认 deepseek-chat |
| EMBEDDING_API_KEY | 向量模型 Key，未设置时使用 LLM_API_KEY |
| EMBEDDING_BASE_URL | 向量服务地址，默认 https://dashscope.aliyuncs.com/compatible-mode |
| EMBEDDING_MODEL | 向量模型，默认 text-embedding-v4 |
| SIMLECT_INTERNAL_TOKEN | 内部接口令牌，单体、Agent、MCP 必须一致 |
| ADMIN_PASSWORD | 管理端密码，生产环境必须设置强密码 |
| MYSQL_HOST MYSQL_PORT MYSQL_USER MYSQL_PASSWORD | 数据库连接 |
| REDIS_HOST REDIS_PORT REDIS_PASSWORD | Redis 连接 |
| RABBIT_HOST RABBIT_PORT RABBIT_USER RABBIT_PASSWORD | RabbitMQ 连接 |
| ES_URIS | Elasticsearch 地址 |
| ALIPAY_APPID ALIPAY_APP_PRIVATE_KEY | 支付宝配置，不配置时无法真实支付 |
| AMAP_KEY | 高德 Web 服务 Key，用于地址解析 |
| PROJECT_FOLDER | 上传文件目录 |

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

## 和微服务版的区别

- 不需要 Nacos、Sentinel、Seata
- 业务代码在同一个 JVM 内调用，接口路径和鉴权方式保持不变
- 原网关的路径重写、跨域校验和登录校验由单体过滤器完成
- Agent 和 MCP 仍是独立进程，通过 HTTP 调单体，请求带内部令牌
- 10 个业务库合并为 1 个 simlect 库

## 验证

启动后可以访问：

- http://127.0.0.1:8080/actuator/health
- http://127.0.0.1:7050/health
- http://127.0.0.1:7060/health

## 开发说明

单体版复用原微服务的业务模块，没有复制业务代码。修改业务逻辑时，微服务和单体共用同一批模块代码。单体相关的改动集中在 Simlect-monolith 模块、deploy/monolith 和 sql/monolith。
