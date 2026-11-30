# P5 执行提示词：需求6 多子问题 Planner + Subagent + 复合卡片

## 角色

你是执行 AI-5，负责多子问题拆解、只读子 Agent 并行/依赖执行、主 Agent 汇总和复合卡片前端。你不改 MCP 工具、搜索筛选、画像注入（P4），也不改 Java/管理端。

## 开始前必读

1. 读取 `tasks/v1.0/T1_需求概括.md`，重点第 3、4.6、5、6.5、7、8、9 节。
2. 读取当前代码：
   - `Simlect-backend/Simlect-agent/app/graph/builder.py`
   - `app/graph/state.py`
   - `app/graph/nodes.py`
   - `app/graph/runner.py`
   - `app/services/agent_runtime.py`
   - `app/memory/post_turn.py`
   - `app/memory/models.py`
   - `app/services/llm_factory.py`
   - `app/services/mcp_tool_router.py`（只读契约，不修改）
   - `app/services/stream_service.py`
   - `Simlect-front/Simlect-web/src/components/agent/AgentChatItem.vue`
   - `Simlect-front/Simlect-web/src/components/agent/AgentProductList.vue`
   - `Simlect-front/Simlect-web/src/components/agent/AgentOrderList.vue`
   - `Simlect-front/Simlect-web/src/utils/agentMessageRender.ts`
3. 不要调用 `audreator-req-fast` 技能。

## 工作区

- 分支：`feat/agent-multi-question`
- worktree：`D:\Simlect-AI-Mall-wt\p5-multi`
- 基线：`integration/base`

## 目标

- 单问题走现有 Agent 流程，行为不变。
- 多子问题：planner 拆解 -> 最多 5 个只读子 Agent -> 独立并行/依赖串行 -> 主 Agent 汇总 -> 一条复合卡片回复。
- 含写操作的 query 不拆，直接回退单 Agent，避免并发写和确认卡冲突。
- 子 Agent 不推流，主 Agent 汇总时推流。

## 文件归属

允许修改/新增：

- `Simlect-backend/Simlect-agent/app/graph/state.py`
- `app/graph/builder.py`
- `app/graph/nodes.py`
- `app/graph/runner.py`
- `app/services/agent_runtime.py`
- `app/memory/post_turn.py`
- `app/memory/models.py`（如需要在 state 中加 multi 字段）
- `app/services/multi_agent_service.py`（新）
- `app/prompts/multi_planner.txt`（新）
- `app/prompts/multi_synthesis.txt`（新）
- `app/config/settings.py`（只加 `MULTI_*` 字段）
- `tests/test_multi_agent.py`（新）
- `tests/test_multi_post_turn.py`（新）
- `Simlect-front/Simlect-web/src/components/agent/AgentChatItem.vue`
- `Simlect-front/Simlect-web/src/components/agent/AgentMultiResult.vue`（新）
- `Simlect-front/Simlect-web/src/utils/agentMessageRender.ts`

禁止修改：

- `app/mcp/**`
- `app/services/mcp_tools_service.py`
- `app/services/mcp_tool_router.py`
- `app/services/product_service.py`
- `app/services/product_search_query.py`
- `app/services/context_builder.py`
- `app/services/agent_service.py`
- `app/services/action_execute_service.py`
- `app/services/pending_action_service.py`
- `app/api/routes/agent.py`
- `Simlect-front/Simlect-web/src/components/agent/AgentConfirmCard.vue`
- `Simlect-front/Simlect-web/src/views/agent/AgentSendPanel.vue`
- `Simlect-front/Simlect-admin/**`
- Java/SQL 文件

## 设置

`app/config/settings.py` 只加：

- `multi_max_tasks: int = 5`
- `multi_task_timeout_seconds: int = 20`
- `multi_total_timeout_seconds: int = 60`
- `multi_subagent_max_react_rounds: int = 2`

如与其他分支 settings 冲突，只保留本组字段，合并时由集成方处理。

## Planner

新增 `app/services/multi_agent_service.py`：

- `looks_multi_question(user_text) -> bool`：
  - 连接词：然后/另外/还有/顺便/同时/并且/以及/接着
  - 多个问号、多个意图动词（查订单/退款/搜商品/物流/评价/优惠券）
  - 长度门槛，过短不拆
- `plan_tasks(user_id, user_text, llm_messages) -> MultiPlan`：
  - 先用规则；不确定时调用 `create_memory_llm()`，temperature 0，输出 JSON。
  - Prompt `multi_planner.txt` 要求：
    ```json
    {
      "need_split": true,
      "reason": "",
      "tasks": [
        {"id": "t1", "question": "...", "kind": "product_search|order|logistics|coupon|policy|other", "depends_on": []}
      ]
    }
    ```
  - 校验：`need_split=false` 回退单 Agent；`tasks` 为空/超过 5 个/JSON 非法 -> 回退单 Agent。
  - 如果任一 task 是写操作（下单/退款/确认收货/评价/签到）-> 整个 query 回退单 Agent，不拆。
  - 依赖只允许指向前面 task；最大深度 2；不允许环。
- `MultiPlan` dataclass：`need_split`、`tasks`。

## 子 Agent 执行

`multi_agent_service.run_tasks(plan, state) -> list[TaskResult]`：

- 工具子集：
  - `product_search`：`SEARCH_PRODUCTS`、`GET_PRODUCT_DETAIL`
  - `order`：`QUERY_ORDERS`、`QUERY_LOGISTICS`、`QUERY_COMMENT`
  - `logistics`：`QUERY_LOGISTICS`、`QUERY_ORDERS`
  - `coupon`：`QUERY_USER_COUPONS`
  - `policy`：空工具，直接回答
  - `other`：只允许 READ 工具，最多 3 个
- 每个子 Agent：
  - System prompt：任务边界 + 只读 + 不编造 + 输出简洁事实。
  - Human prompt：任务问题 + 依赖任务结果（JSON）+ 当前用户上下文（来自 state 的 llm_messages 中的 system/关键文本；不要塞完整历史）。
  - `llm = create_chat_llm().bind_tools(tools)`，最多 `multi_subagent_max_react_rounds` 轮。
  - 工具调用走 `mcp_tool_router.invoke`；写工具一律拒绝并返回“需主 Agent 处理”。
  - 不调用 `stream_service`，不推流。
  - 单任务 `asyncio.wait_for(..., timeout=multi_task_timeout_seconds)`。
- 依赖调度：
  - 拓扑分波；同波 `asyncio.gather(return_exceptions=True)`。
  - 依赖结果注入 `dependency_results`；依赖失败则跳过该任务并记录原因。
- 总超时 `multi_total_timeout_seconds`；超时返回已完成结果 + 未完成说明。
- 取消：每波前后检查 `rt.is_cancelled(user_id, message_id)`；取消则返回 `cancelled`，走 cleanup。
- `TaskResult`：`task_id`、`question`、`content`、`tool_biz`、`assistant_cards`、`biz_type`、`error`。

## Graph 集成

`app/graph/state.py` 增加：

- `multi_mode: bool`
- `multi_tasks: list[dict]`
- `multi_results: list[dict]`

`app/graph/builder.py` 拓扑：

```text
entry -> build_context -> planner
planner -> agent_loop（单问题）
planner -> multi_executor（多问题）
multi_executor -> multi_synthesize -> finalize
finalize -> post_turn -> cleanup
```

新增节点：

- `planner_node`：调用 `multi_agent_service.plan_tasks`；单问题设置 `multi_mode=false`，路由 `agent_loop`；多问题设置 `multi_mode=true`，路由 `multi_executor`。
- `multi_executor_node`：调用 `run_tasks`；写入 `multi_results`；路由 `multi_synthesize` 或 `cleanup`（取消）。
- `multi_synthesize_node`：见下节。

`_after_planner` / `_after_multi_executor` 条件边按 `cancelled`、`multi_mode` 路由。

## 汇总与复合卡片

`multi_synthesize_node`：

- 输入：原始 `user_text`、`multi_results`。
- 用主模型（`create_chat_llm`）生成一段汇总文本；prompt `multi_synthesis.txt`：
  - 不编造；只基于子结果。
  - 分开回答每个子问题，最后可给一句综合建议。
  - 不输出 JSON 数组；卡片由系统渲染。
- 流式：使用 `rt.stream_llm_turn` 推最终汇总文本；子 Agent 不推流。
- 组装复合卡片 JSON：

```json
{
  "type": "MULTI_RESULT",
  "intro": "已分别处理你的问题",
  "blocks": [
    {"kind": "text", "text": "..."},
    {"kind": "product_list", "intro": "...", "products": [...]},
    {"kind": "order_list", "orders": [...]}
  ]
}
```

- 规则：
  - 先放汇总文本 block。
  - 每个子任务的结果按顺序追加：商品卡 -> `product_list`；订单卡 -> `order_list`；纯文本 -> 合并到 text block 或单独 text block。
  - 商品去重；最多 20 个。
  - 不包含写操作/确认卡。
- 输出 state：
  - `chunks=[json.dumps(MULTI_RESULT)]`
  - `biz_type="multi_result"`
  - `biz_data` 可为 `{"taskCount": n}`
  - `assistant_cards=None`
- `agent_runtime.finalize_agent_response`：
  - 如果 `biz_type=="multi_result"` 或 assistant 是 `MULTI_RESULT` JSON，跳过现有商品/订单卡解析，直接 `push_done` + `complete_message`。
  - 不破坏原有单问题路径。
- `post_turn`：
  - `assistant_text` 为 MULTI_RESULT JSON 时，解析所有 `product_list` blocks，按出现顺序汇总 `lastSearchResults`（最多 12）。
  - 普通路径不变。

## 前端

`AgentChatItem.vue`：

- 识别 `bizType==='multi_result'` 或 `assistantMessage` JSON `type==='MULTI_RESULT'`。
- 渲染 `AgentMultiResult.vue`；不要把 JSON 当纯文本显示。
- 保留现有 product/order/action 卡片逻辑。

新增 `AgentMultiResult.vue`：

- props：`data`（MULTI_RESULT JSON）。
- 按 `blocks` 顺序：
  - `text`：Markdown 渲染，复用 `renderAgentMessageHtml`。
  - `product_list`：复用 `AgentProductList`。
  - `order_list`：复用 `AgentOrderList`。
- 空 blocks/异常时降级为 intro 文本。
- 移动/PC 样式兼容。

`agentMessageRender.ts`：

- 增加 MULTI_RESULT JSON 清洗/识别辅助；不要破坏现有商品 JSON 清洗。

## 测试

新增：

- `tests/test_multi_agent.py`
  - 单问题不拆。
  - 两个独立任务并行（用 fake delay 验证总耗时小于串行）。
  - 依赖任务按序执行，依赖结果注入。
  - 超过 5 个截断。
  - 含写操作回退单 Agent。
  - 子任务失败隔离、总超时、取消。
  - JSON 非法回退。
- `tests/test_multi_post_turn.py`
  - MULTI_RESULT 多个商品 block 汇总 `lastSearchResults`。
  - 普通消息不回归。
- 现有测试全部回归。

前端：

```powershell
cd Simlect-front\Simlect-web
npm run build
```

## 验收

- “我要买零食，然后查一下我的订单”拆成 2 个任务并行，返回一条复合卡片（商品 + 订单）。
- “查订单，然后退款”含写操作，不拆，回退单 Agent。
- 5 个以上任务截断并提示。
- 子任务失败不影响其他结果。
- 取消/超时可用。
- 单问题聊天行为与现状一致。
- 前端构建零 warning。

## Playwright 纯前端测试

共享脚手架已存在：`Simlect-front/Simlect-web/playwright.config.ts`、`e2e/fixtures.ts`、`e2e/smoke.spec.ts`。不要修改这些共享文件、`package.json` 或 `test:e2e` 脚本。

新增 `Simlect-front/Simlect-web/e2e/agent-multi-result.spec.ts`：

- `mockWebSession(page)` + `mockAgentHistory(page, [...])`，进入 `/ai-assistant`。
- mock 一条 `bizType=multi_result`、assistantMessage 为 `MULTI_RESULT` JSON 的历史消息，blocks 含：
  - 汇总文本
  - 商品列表（2 个商品）
  - 订单列表（1 个订单）
- 断言复合卡片按 blocks 顺序渲染：文本、商品卡、订单卡都可见，JSON 原始串不显示。
- 再 mock 一条空/损坏 MULTI_RESULT，断言降级为 intro 文本，不白屏。
- 可选：用 `installFakeWebSocket` 模拟一条流式 `DONE` 消息，断言复合卡片在流结束后出现。
- 纯前端 mock，不依赖后端；不要用 `**/api/**` 过宽路由。

运行：

```powershell
cd Simlect-front\Simlect-web
npm run test:e2e -- e2e/agent-multi-result.spec.ts
```

要求通过且无 pageerror。

## Git 与提交

- 只在本分支/worktree 提交。
- UTF-8 无 BOM 提交信息，`git commit -F`。
- 不 push、不 force、不格式化全仓。

## 完成报告

1. 变更文件清单。
2. Planner schema 与规则。
3. 子 Agent 工具子集/超时/依赖策略。
4. 复合卡片 schema。
5. 测试与 warning 情况。
6. 给集成方的注意事项（state 字段、finalize/post_turn 改动）。
