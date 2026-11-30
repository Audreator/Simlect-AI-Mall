# P2 执行提示词：需求2 用户画像后端与提取模块

## 角色

你是执行 AI-2，负责需求 2 的后端数据、聚合接口、画像提取模块和后台查看。你不负责把画像接入 Agent 上下文/搜索，那部分由 P4 消费你提供的接口。

## 开始前必读

1. 读取 `tasks/v1.0/T1_需求概括.md`，重点第 3、4.2、5、6.2、7、8、9 节。
2. 读取当前代码：
   - `Simlect-backend/Simlect-user` 的 `UserAgentInternalController`、`UserBrowseHistoryServiceImpl`、`UserBrowseHistoryMapper`、`UserMemberProfileServiceImpl`、`UserInfo`
   - `Simlect-backend/Simlect-order` 的 `OrderAgentInternalController`、`OrderInfoServiceImpl`、`OrderItem`
   - `Simlect-backend/Simlect-search` 的 `SearchController`、`UserSearchKeyword` 相关 Mapper
   - `Simlect-backend/Simlect-agent` 的 `app/services/llm_factory.py`、`app/config/settings.py`、`app/services/java_internal_client.py`、`app/services/redis_service.py`
   - `Simlect-front/Simlect-admin/src/views/user/UserList.vue`、`src/utils/Api.js`
3. 不要调用 `audreator-req-fast` 技能；不要做需求分析，只执行本提示词。

## 工作区

- 分支：`feat/user-ai-profile`
- worktree：`D:\Simlect-AI-Mall-wt\p2-profile`
- 基线：`integration/base`

## 目标

- 新增 `user_ai_profile` 表与 `user_browse_history.browse_count`。
- 提供画像源数据聚合、画像读写、地址列表、订单统计、最近搜索词接口。
- 新增 Python `user_profile_service`，负责 Redis 缓存、懒刷新、DeepSeek Flash 抽取。
- 管理端用户详情可查看/刷新/清空画像。

## 文件归属

允许修改/新增：

- `Simlect-backend/Simlect-user/**`
- `Simlect-backend/Simlect-order/**`（只加画像统计接口；不改订单状态机/支付/退款逻辑）
- `Simlect-backend/Simlect-search/src/main/java/com/simlect/controller/internal/SearchAgentInternalController.java`（新文件）
- `sql/22_user_ai_profile.sql`
- `Simlect-backend/Simlect-agent/app/services/user_profile_service.py`（新文件）
- `Simlect-backend/Simlect-agent/app/services/user_profile_client.py`（新文件）
- `Simlect-backend/Simlect-agent/prompts/profile_extract.txt`（新文件）
- `Simlect-backend/Simlect-agent/app/config/settings.py`（只加 `PROFILE_LLM_*` 配置）
- `Simlect-backend/Simlect-agent/tests/test_user_profile_service.py`（新文件）
- `Simlect-front/Simlect-admin/src/views/user/UserList.vue`
- `Simlect-front/Simlect-admin/src/views/user/UserAiProfileDrawer.vue`（新文件）
- `Simlect-front/Simlect-admin/src/utils/Api.js`（只加画像条目）

禁止修改：

- `Simlect-backend/Simlect-agent/app/graph/**`
- `Simlect-backend/Simlect-agent/app/services/context_builder.py`
- `Simlect-backend/Simlect-agent/app/services/product_service.py`
- `Simlect-backend/Simlect-agent/app/mcp/**`
- `Simlect-backend/Simlect-product/**`
- `Simlect-front/Simlect-web/**`
- RAG 文档导入（P1）和管理端客服记录（P6）文件

## 数据模型

`sql/22_user_ai_profile.sql`：

```sql
USE simlect_user;

ALTER TABLE user_browse_history
  ADD COLUMN browse_count INT NOT NULL DEFAULT 1 COMMENT '浏览次数';

CREATE TABLE IF NOT EXISTS user_ai_profile (
  user_id VARCHAR(32) NOT NULL PRIMARY KEY,
  profile_json JSON NULL,
  profile_text VARCHAR(2000) NULL,
  version INT NOT NULL DEFAULT 1,
  source_hash VARCHAR(64) NULL,
  model VARCHAR(64) NULL,
  last_refresh_time DATETIME NULL,
  update_time DATETIME NOT NULL
) COMMENT '用户 AI 画像';
```

注意：已有 `user_browse_history` 数据需要把 `browse_count` 初始化为 1；迁移脚本要可重复执行。

## Java 接口

### 用户服务

在 `UserAgentInternalController` 增加：

- `POST /internal/user/agent/profileSource` body `{userId}`
  - user：昵称、性别、加入天数、会员等级、成长值、连续签到/累计签到/补签已用
  - browseTop：按 `browse_count desc, browse_time desc` Top 20，含商品名
  - favoritesTop：Top 20
  - recentKeywords：通过 Feign 调 search 新内部接口，Top 10
  - coupons：未使用数、即将过期数（可选，失败不影响主流程）
- `POST /internal/user/agent/profile/get` body `{userId}`
- `POST /internal/user/agent/profile/save` body `{userId, profileJson, profileText, sourceHash, model}`
- `POST /internal/user/agent/profile/clear` body `{userId}`
- `POST /internal/user/agent/address/list` body `{userId}`
  - 返回 addressId、addressee、phone、address、defaultType；按默认优先排序
  - 只返回当前用户数据
- `POST /internal/user/agent/signStatus` body `{userId, yearMonth}`
  - 返回当月签到日历、连续天数、累计天数、今日是否已签
  - 供 MCP `QUERY_SIGN_STATUS` 使用；不返回其他用户数据

管理端：

- `POST /admin/user/aiProfile/get`
- `POST /admin/user/aiProfile/refresh`
- `POST /admin/user/aiProfile/clear`

### 订单服务

新增独立内部控制器或扩展 `OrderAgentInternalController`（只加方法，不改现有订单查询行为）：

- `POST /internal/order/agent/profileStats` body `{userId, days}`
  - orderCount、paidOrderCount、totalSpend、avgOrderAmount、lastOrderDaysAgo
  - recentItems：最近 90 天订单商品快照（productId、productName、buyCount、itemAmount、orderTime）
  - 只统计该用户，排除已删除订单
  - 金额以 `order_info.amount` 为准

### 搜索服务

新增 `SearchAgentInternalController`（新文件，避免和 P1 的 RAG 控制器冲突）：

- `POST /internal/search/agent/recentKeywords` body `{userId, limit}`
  - 从 `user_search_keyword` 按 keyword 聚合 count、lastTime
  - 只查该用户

## 浏览次数

修改 `UserBrowseHistoryMapper` / XML / `UserBrowseHistoryServiceImpl.recordBrowse`：

- 浏览时执行 `INSERT ... ON DUPLICATE KEY UPDATE browse_count = browse_count + 1, browse_time = NOW()`
- 保留 `uk_browse_user_product` 唯一键
- 新增查询 `selectTopByUserId(userId, limit)`，返回 productId、browseCount、browseTime
- 现有 `loadBrowsePage` 行为不变

## Python 画像服务

新增 `user_profile_client.py`：

- 用 httpx 调 Java 内部接口，带 `X-Internal-Token`
- 方法：`profile_source`、`get_profile`、`save_profile`、`clear_profile`、`order_stats`、`recent_keywords`、`list_addresses`
- 不修改 `java_internal_client.py`，避免和 P4 冲突

新增 `user_profile_service.py`：

- Redis key：`mall:user:ai_profile:{userId}`，TTL 7 天
- `async def prepare_session(user_id) -> dict | None`：
  - 先读 Redis；命中直接返回
  - 未命中读 Java `profile/get`
  - 仍无则返回空画像，并后台触发 refresh
- `async def refresh_if_stale(user_id, force=False)`：
  - Redis NX 锁 `mall:user:ai_profile:lock:{userId}`，TTL 120s
  - 判断 `last_refresh_time` 是否超过 12h
  - 聚合源数据 -> 调小模型 -> 校验 JSON -> 保存 Java + Redis
- `async def get_profile_text(user_id) -> str`：只返回 `profile_text`，供 P4 注入上下文
- 失败只记录日志，不阻塞聊天；不抛到调用方
- 输入窗口：订单 180 天、浏览 Top 20、搜索词 Top 10、收藏 Top 20
- 模型配置：`PROFILE_LLM_API_KEY/BASE_URL/MODEL/TIMEOUT`，留空回落 `MEMORY_LLM_*` 或主 `LLM_*`
- `profile_extract.txt` 要求只输出 JSON，字段与需求概括 4.2 一致；禁止输出手机号/地址/邮箱；temperature 低

画像 JSON 必须校验：

- `version`、`summary`、`preferences`、`dislikes`、`behavior`、`member`、`confidence`、`updatedAt`
- 缺少可选字段用默认值补齐；非法 JSON 丢弃并保留旧画像

## 管理端

`UserList.vue` 增加“AI 画像”操作：

- 打开 `UserAiProfileDrawer.vue`
- 展示 profile_text、profile_json 格式化、last_refresh_time、model、version
- 按钮：刷新、清空
- 失败提示可读，不暴露内部堆栈

`Api.js` 只加画像相关条目。

## 验收

- 新用户可读到空画像；不报错。
- 有订单/浏览的用户可生成画像；Redis 有缓存；12h 内不重复刷新。
- 浏览同一商品多次，`browse_count` 递增。
- 画像 JSON 不含手机号/地址/邮箱。
- 画像服务失败时聊天仍正常。
- 管理端可看/刷新/清空。
- 地址接口只返回当前用户地址。

## 测试与命令

```powershell
mvn -q -pl Simlect-common,Simlect-user,Simlect-order,Simlect-search -am test
mvn -q -pl Simlect-user,Simlect-order,Simlect-search -am package -DskipTests
```

Python：

```powershell
cd Simlect-backend\Simlect-agent
.\.venv\Scripts\python.exe -m pytest tests/test_user_profile_service.py -q
.\.venv\Scripts\python.exe -m compileall -q app
```

前端：

```powershell
cd Simlect-front\Simlect-admin
npm run build
```

要求零 warning；测试覆盖浏览计数、画像读写、刷新锁、JSON 校验、失败降级、地址归属。

## 契约输出（必须报告）

- Java 接口路径、请求/响应字段
- 画像 JSON schema 与 profile_text 示例
- Redis key/TTL
- `user_profile_service` 的公开方法签名
- 给 P4 的接入说明：在 `agent_service.send_message` 调 `prepare_session`，在 `context_builder.build_context_block` 注入 `get_profile_text`

## Playwright 纯前端测试

共享脚手架已存在：`Simlect-front/Simlect-admin/playwright.config.ts`、`e2e/fixtures.ts`、`e2e/smoke.spec.ts`。不要修改这些共享文件、`package.json` 或 `test:e2e` 脚本。

新增 `Simlect-front/Simlect-admin/e2e/user-profile.spec.ts`：

- `mockAdminSession(page)` 后进入用户管理页。
- mock 用户列表、画像 get/refresh/clear 接口。
- 点击“AI 画像”，断言抽屉展示 profile_text、JSON、更新时间。
- 点击刷新，断言调用刷新接口并更新展示；点击清空，断言二次确认后清空。
- 纯前端 mock，不依赖 Java/MySQL/Redis。

运行：

```powershell
cd Simlect-front\Simlect-admin
npm run test:e2e -- e2e/user-profile.spec.ts
```

要求通过且无 pageerror。不要用 `**/api/**` 过宽路由。

## Git 与提交

- 只在本分支/worktree 提交。
- 提交信息 UTF-8 无 BOM，`git commit -F`。
- 不 push、不 force、不格式化全仓。
- 提交前确认只包含归属文件。

## 完成报告

1. 变更文件清单。
2. SQL 与接口契约。
3. 画像 schema、prompt、模型配置。
4. 测试命令与结果。
5. warning 情况。
6. P4 接入注意事项。
