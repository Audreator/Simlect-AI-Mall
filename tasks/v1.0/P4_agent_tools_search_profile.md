# P4 执行提示词：需求4/5 Agent 侧 + 需求2 画像消费

## 角色

你是执行 AI-4，负责 Agent 侧的：商品筛选、画像消费、MCP 下单/签到工具、确认卡与支付跳转。你不负责多子问题编排（P5），也不改 Java 后端/数据库/管理端。

## 开始前必读

1. 读取 `tasks/v1.0/T1_需求概括.md`，重点第 3、4.2、4.4、4.5、5、6.2、6.3、6.4、7、8、9 节。
2. 读取当前 Agent 代码：
   - `Simlect-backend/Simlect-agent/app/mcp/tools.py`
   - `app/services/mcp_tool_router.py`
   - `app/services/mcp_tools_service.py`
   - `app/services/product_service.py`
   - `app/services/product_search_query.py`
   - `app/services/search_recommend_service.py`
   - `app/rag/retriever.py`
   - `app/memory/context_builder.py`
   - `app/services/agent_service.py`
   - `app/services/redis_service.py`
   - `app/services/pending_action_service.py`
   - `app/services/action_execute_service.py`
   - `app/api/routes/agent.py`
   - `app/utils/biz_payload.py`
   - `app/harness/guardrails/tool_guard.py`
   - `app/config/settings.py`
3. 读取前端：
   - `Simlect-front/Simlect-web/src/components/agent/AgentConfirmCard.vue`
   - `Simlect-front/Simlect-web/src/views/agent/AgentSendPanel.vue`
   - `Simlect-front/Simlect-web/src/api/modules.ts`
   - `Simlect-front/Simlect-web/src/utils/checkout.ts`
4. 不要调用 `audreator-req-fast` 技能。

## 工作区

- 分支：`feat/agent-tools-search`
- worktree：`D:\Simlect-AI-Mall-wt\p4-agent`
- 基线：`integration/base`

## 依赖契约

### 来自 P2（画像）

- Python 新文件 `app/services/user_profile_service.py`：
  - `prepare_session(user_id)`、`get_profile(user_id)`、`get_profile_text(user_id)`
- Python 新文件 `app/services/user_profile_client.py`：
  - `list_addresses(user_id)`
- Java 内部接口：
  - `/internal/user/agent/address/list`
  - `/internal/user/agent/signStatus`
  - `/internal/order/agent/profileStats`

### 来自 P3（品牌/筛选）

- `product_info.brand/brand_status`；只有 `brand_status=2` 参与筛选。
- `/internal/product/agent/brands`：已通过品牌列表。
- `/internal/product/agent/categories`：分类列表。
- `/internal/product/agent/getDetail`：SKU 带 stock。
- `/internal/stock/batchGet`：按 productIds 返回总库存。
- ES `simlect-index` 有 `brand` keyword；RAG metadata 有 `brand/categoryId/minPrice/maxPrice`。

### 来自 P1（知识库）

- `dataType=knowledge_chunk`；metadata 含 `docId/chunkId/headingPath/sourceName/pageFrom/pageTo`。
- P4 在 Python `rag/retriever.py` 扩展检索时使用这些字段。

## 文件归属

允许修改/新增：

- `Simlect-backend/Simlect-agent/app/mcp/tools.py`
- `app/services/mcp_tool_router.py`
- `app/services/mcp_tools_service.py`
- `app/services/product_service.py`
- `app/services/product_search_query.py`
- `app/services/search_recommend_service.py`
- `app/rag/retriever.py`
- `app/memory/context_builder.py`
- `app/services/agent_service.py`
- `app/services/redis_service.py`
- `app/services/pending_action_service.py`
- `app/services/action_execute_service.py`
- `app/services/order_service.py`
- `app/services/commerce_client.py`（新）
- `app/api/routes/agent.py`
- `app/utils/biz_payload.py`
- `app/harness/guardrails/tool_guard.py`
- `app/config/settings.py`（只加 commerce 相关配置；不要改 profile/multi 字段）
- `app/constants.py`（如需要）
- `tests/test_*.py`（新增/相关）
- `Simlect-front/Simlect-web/src/components/agent/AgentConfirmCard.vue`
- `Simlect-front/Simlect-web/src/views/agent/AgentSendPanel.vue`
- `Simlect-front/Simlect-web/src/api/modules.ts`
- `Simlect-front/Simlect-web/src/utils/checkout.ts`（仅当 handoff 需要）

禁止修改：

- `app/graph/**`（P5 负责）
- `app/memory/post_turn.py`、`app/services/agent_runtime.py`（P5 负责）
- `Simlect-front/Simlect-web/src/components/agent/AgentChatItem.vue`、`AgentMultiResult.vue`、`utils/agentMessageRender.ts`（P5 负责）
- `Simlect-backend/Simlect-{user,order,product,stock,search}`（P2/P3/P1 负责）
- `Simlect-front/Simlect-admin/**`
- `sql/**`

## 第一部分：商品筛选 + 画像消费

### 1. 知识检索扩展

`app/rag/retriever.py`：

- `_vector_search` 支持 `data_type` 列表，构建 `terms` filter，例如 `["faq","knowledge_chunk"]`。
- `search_faq` 同时查 FAQ + 知识分片；结果拼接时带 `[来源: sourceName / headingPath]`。
- 产品关键词/向量检索增加 filters 参数：`min_price`、`max_price`、`brand`、`category_id`。
  - ES keyword bool filter：range `minPrice/maxPrice`，term `brand`/`categoryId`。
  - 向量 knn filter 使用 metadata（P3 已写入）；若字段不存在，退化为召回后过滤。
- 保留现有标题相关性过滤和 RRF。

### 2. 筛选项提取

`app/services/product_search_query.py`：

- 新增 `SearchConstraints` dataclass：`min_price`、`max_price`、`brand`、`category_id`、`in_stock`、`sort`、`explicit`。
- `parse_search_constraints(text, brand_dict, category_dict)`：
  - 价格：`100元以下`、`100-200`、`不超过200`、`200以上`、`100到200`等。
  - 品牌：按已通过品牌列表精确/别名匹配；大小写不敏感。
  - 分类：按分类名/别名匹配。
  - 排序：`销量/热销` -> sales；`价格从低到高` -> priceAsc；`从高到低` -> priceDesc。
  - 只提取显式表达；`便宜/高端/大牌`不直接当硬过滤，交给画像软排序或 LLM 低置信兜底。
- 品牌/分类词典来源：调 P3 内部接口，Redis 缓存 1 小时；失败返回空词典，不阻塞搜索。
- LLM 兜底：仅当规则未命中且文本含模糊偏好时调用轻量模型，输出 JSON + confidence；confidence < 0.8 丢弃。

### 3. 搜索服务

`app/services/product_service.py`：

- `search_products` 增加 `constraints`、`profile` 参数。
- 关键词/向量检索传入 filters；加载商品后再次按 constraints 过滤（价格区间相交、品牌、分类、库存）。
- 库存：调 `/internal/stock/batchGet`；失败则不过滤 inStock，并记录日志。
- 显式 constraints 为硬过滤；画像只做软排序：
  - 无显式条件且 query 模糊/推荐时，优先画像偏好品类/品牌，但不排除其他商品。
  - 排序权重：命中偏好品类/品牌加分；价格在画像区间加分。
- 空结果不静默放宽：`format_search_tool_message` 明确“未找到符合价格/品牌条件的商品”，并给出放宽建议。
- `search_recommend_service.load_recommend_products` 优先用画像品类；无画像回落浏览/热销。

### 4. 画像注入

`app/memory/context_builder.py`：

- `build_agent_messages` 内 `await user_profile_service.get_profile_text(user_id)`；失败返回空串。
- `build_context_block(memory, profile_text=None)` 增加“用户画像（仅供个性化，不泄露）”段落，最多 800 字。
- 不改 `nodes.py` 签名；由 `build_agent_messages` 内部完成。

`app/services/agent_service.py`：

- `send_message` 开始处 `try: await user_profile_service.prepare_session(user_id) except: log`。
- 新增 `client_type` 参数，写入 `redis_service.save_client_type(user_id, client_type)`。

`app/services/redis_service.py`：

- 新增 key `mall:agent:clienttype:userId:{userId}`，TTL 30 分钟；`save_client_type/get_client_type`。

## 第二部分：MCP 新工具

### 1. 工具定义

`app/mcp/tools.py` 增加：

- `LIST_ADDRESSES`：args `userId`。
- `RESOLVE_SKU`：args `userId`、`productId`、`selections`（对象，可选）、`propertyValueIds`（可选）。
- `PROPOSE_PLACE_ORDER`：args `userId`、`productId`、`propertyValueIds`、`buyCount`、`addressId`（可选）、`preferCheckout`（可选布尔）。
- `QUERY_SIGN_STATUS`：args `userId`、`yearMonth`（可选）。
- `PROPOSE_SIGN_IN`：args `userId`。

描述要求：

- `PROPOSE_PLACE_ORDER` 明确“用户要下单/买这个时调用；用户要选地址/用券/不确定时 preferCheckout=true；不要先 QUERY_ORDERS”。
- `RESOLVE_SKU` 明确“用户说颜色/尺码/规格时先解析 SKU，不要猜 propertyValueIds”。
- `QUERY_SIGN_STATUS` 明确“查签到状态，不是签到”。
- `PROPOSE_SIGN_IN` 明确“签到提案，需确认”。

### 2. 路由与白名单

`app/services/mcp_tool_router.py`：

- `tool_guard` 增加 5 个工具；READ/WRITE 分类正确。
- `_to_mcp_args` 增加新工具参数映射；搜索参数新增 `minPrice/maxPrice/brand/categoryId/inStock/sort`。
- 保持强制覆盖 userId。

`app/harness/guardrails/tool_guard.py`：

- READ_TOOLS 增加 `LIST_ADDRESSES`、`RESOLVE_SKU`、`QUERY_SIGN_STATUS`。
- WRITE_TOOLS 增加 `PROPOSE_PLACE_ORDER`、`PROPOSE_SIGN_IN`。

### 3. 工具实现

`app/services/mcp_tools_service.py` 增加：

- `list_addresses(user_id)`：调 P2 内部地址接口；格式化文本，标出默认地址；不返回他人地址。
- `resolve_sku(user_id, product_id, selections=None, property_value_ids=None)`：
  - 调 `java_internal_client.get_product_detail(product_id)`；
  - 用 propertyValues 把 selections（如 `{"颜色":"红色","尺码":"XL"}`）映射到 propertyValueIds；
  - 找到匹配 SKU，返回 propertyValueIds/hash/price/stock；
  - 多候选返回候选列表让 LLM 追问；无匹配返回明确失败。
- `propose_place_order(...)`：
  - 校验商品在售、SKU 存在、buyCount 1..上限、库存足够；
  - `preferCheckout=true` 或用户要券/无默认地址 -> 创建 `CHECKOUT_HANDOFF` pending；
  - 否则取默认地址，创建 `PLACE_ORDER` pending；
  - summary/details 包含商品名、SKU、数量、单价、总价、地址；
  - 返回 `_propose_reply` 风格 + `【act_xxx】`。
- `query_sign_status(user_id, year_month=None)`：
  - 调 P2 `/internal/user/agent/signStatus`；格式化连续/累计/今日是否已签。
- `propose_sign_in(user_id)`：
  - 先查状态；已签到返回“今天已经签到过了”；
  - 未签到创建 `SIGN_IN` pending。

新增 `app/services/commerce_client.py`：

- `post_internal_json(path, body)`：X-Internal-Token。
- `post_user_json(path, token, body)`、`post_user_form(path, token, data)`：用户 token。
- 供 MCP 读接口和 confirm 写接口使用；不要污染 `java_internal_client`。

### 4. 确认执行

`app/services/pending_action_service.py`：

- `confirm` 返回值从 `(actionType, ok, msg)` 改为 `(actionType, ok, msg, data|None)`。
- 保持现有 NX 锁 + Lua CAS + 业务失败回滚 + 系统异常保持 CONFIRMED。
- 同步更新 `api/routes/agent.py` 和测试。

`app/services/action_execute_service.py`：

- `execute` 返回 `(message, data|None)`。
- `PLACE_ORDER`：
  - 从 pending params 组装 `PostOrderDTO` JSON；
  - `payMethod` 根据 Redis clientType：`pc -> alipay_pc`，其他 `alipay_wap`；
  - `addressId`、`orderFrom=0`、单条 orderList；
  - 调 `/api/order/postOrder` JSON（JavaBridge 新增 `_post_json`）；
  - 返回 `{orderId, payOrderId, amount, redirectUrl: "/payment/"+payOrderId}`。
- `CHECKOUT_HANDOFF`：
  - 不调 Java；返回 `{handoff:"checkout", items:[{productId, propertyValueIds, buyCount, productName, cover, price}], addressId}`；
  - 前端写入 checkout session 后跳 `/checkout`。
- `SIGN_IN`：
  - 调 `/api/sign/sign` 表单；已签到按成功处理；
  - 返回 `{signed:true}`。
- `REFUND/CONFIRM_RECEIPT/PRODUCT_REVIEW/RECOMMENT` 保持原行为，返回 `(msg, None)`。

`app/utils/biz_payload.py`：

- `ACTION_LABELS` 增加 `PLACE_ORDER`、`CHECKOUT_HANDOFF`、`SIGN_IN`。
- `_build_details` 增加下单/SKU/数量/地址/签到信息。
- `build_action_confirm_payload` 保持通用。

### 5. 接口与前端

`app/api/routes/agent.py`：

- `send_message` 增加 `clientType: str | None = Form(None)`，传给 `agent_orchestrator.send_message`。
- `confirm_action` 接收 4 元组，响应：
  ```json
  {"actionType":"PLACE_ORDER","success":true,"resultMessage":"...","data":{...}}
  ```

`Simlect-front/Simlect-web/src/api/modules.ts`：

- `sendMessage` 增加 `clientType`。
- `confirmAction` 返回类型允许 `data`。

`AgentSendPanel.vue`：

- 发送时传 `clientType: isDesktop ? 'pc' : 'mobile'`。

`AgentConfirmCard.vue`：

- `PLACE_ORDER` 成功后展示“去支付”按钮；若有 `data.redirectUrl` 自动/手动 `router.push`。
- `CHECKOUT_HANDOFF` 确认后调用 `saveCheckoutSession(items, 0)`，跳 `/checkout`；不要创建订单。
- `SIGN_IN` 成功展示签到结果。
- 保持现有 REFUND/CONFIRM_RECEIPT/REVIEW 行为。

## 第三部分：安全与边界

- 工具只接收 userId，路由强制覆盖；不信任 LLM 的 userId。
- 地址接口只返回当前用户；日志不打印完整手机号/地址。
- 下单确认限流；pending CAS 保证不重复执行。
- 直接下单不使用优惠券；用券走 `CHECKOUT_HANDOFF`。
- 子 Agent 由 P5 控制；P4 不实现多 Agent。

## 测试

新增/更新：

- `tests/test_product_search_filters.py`：价格/品牌/分类/库存/空结果。
- `tests/test_profile_context.py`：画像文本注入、失败降级。
- `tests/test_order_tools.py`：SKU 解析、默认地址、PLACE_ORDER/CHECKOUT_HANDOFF、鉴权失败。
- `tests/test_sign_tools.py`：签到状态、已签到、提案确认。
- `tests/test_confirm_action_data.py`：confirm 4 元组、route 响应。
- `tests/test_client_type.py`：PC/WAP 选择。
- 现有测试全部回归。

命令：

```powershell
cd Simlect-backend\Simlect-agent
.\.venv\Scripts\python.exe -m pytest tests -q
.\.venv\Scripts\python.exe -m compileall -q app
```

前端：

```powershell
cd Simlect-front\Simlect-web
npm run build
```

## 验收

- “100元以下的零食”能解析价格并筛选；空结果明确提示。
- “小米手机”能按品牌筛选；待复核品牌不命中。
- 画像影响推荐排序，但显式“100元以下”不被覆盖。
- 对话下单：默认地址用户确认后跳支付页；无默认地址/用券用户跳结算页。
- 非本人地址/商品/库存被拒绝；双击确认不重复下单。
- 签到已签/未签/他人均正确。
- 知识库回答带来源。
- 现有退款/确认收货/评价/追评不受影响。

## Playwright 纯前端测试

共享脚手架已存在：`Simlect-front/Simlect-web/playwright.config.ts`、`e2e/fixtures.ts`、`e2e/smoke.spec.ts`。不要修改这些共享文件、`package.json` 或 `test:e2e` 脚本。

新增 `Simlect-front/Simlect-web/e2e/agent-order-sign.spec.ts`：

- `mockWebSession(page)` + `mockAgentHistory(page, [...])`，进入 `/ai-assistant`。
- 用历史消息 mock 一张 `ACTION_CONFIRM` 下单确认卡（actionType=PLACE_ORDER，含商品/SKU/数量/地址详情）。
- 断言卡片展示完整信息；点击确认前 mock `/api/agent/confirmAction` 返回 `{success:true,data:{payOrderId:'pay-1',redirectUrl:'/payment/pay-1'}}`。
- 点击确认后断言出现“去支付”/跳转到 `/payment/pay-1`；mock 支付页所需 `getOrderInfo`/`getPayInfo`，避免真实后端。
- 再加一张 `ACTION_CONFIRM` 签到卡（actionType=SIGN_IN），mock confirm 成功，断言成功文案。
- 再 mock 一条商品搜索历史消息，断言 `AgentProductList` 渲染商品卡。
- 纯前端 mock，不依赖 Gateway/Java/Agent/MySQL/Redis；不要用 `**/api/**` 过宽路由，避免拦截 `/src/api` 模块。

运行：

```powershell
cd Simlect-front\Simlect-web
npm run test:e2e -- e2e/agent-order-sign.spec.ts
```

要求通过且无 pageerror。

## Git 与提交

- 只在本分支/worktree 提交。
- UTF-8 无 BOM 提交信息，`git commit -F`。
- 不 push、不 force、不格式化全仓。

## 完成报告

1. 变更文件清单。
2. 新工具签名、参数、返回。
3. 搜索筛选/画像消费改动。
4. confirm 响应契约。
5. 前端跳转行为。
6. 测试与 warning 情况。
7. 给 P5/P7 的注意事项。
