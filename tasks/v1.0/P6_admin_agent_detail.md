# P6 执行提示词：需求3 管理端客服记录详情

## 角色

你是执行 AI-6，只负责管理端客服记录的长文本展示优化。不改后端，不改其他管理页面。

## 开始前必读

1. 读取 `tasks/v1.0/T1_需求概括.md` 第 3、4.3、8、9 节。
2. 读取：
   - `Simlect-front/Simlect-admin/src/views/setting/AgentMessageList.vue`
   - `Simlect-front/Simlect-admin/src/views/mobile/MobileAgentMessage.vue`
   - `Simlect-front/Simlect-admin/src/components/Table.vue`
   - `Simlect-front/Simlect-admin/src/components/Dialog.vue`、`Drawer.vue`（按现有组件习惯选择）
3. 不要调用 `audreator-req-fast` 技能。

## 工作区

- 分支：`feat/admin-agent-detail`
- worktree：`D:\Simlect-AI-Mall-wt\p6-admin`
- 基线：`integration/base`

## 目标

- AI 回复列悬浮显示完整内容。
- 每行增加“详情”，打开弹窗/抽屉查看完整对话。
- 移动端同样可看全文。
- 长 JSON（商品卡/订单卡/确认卡）格式化展示。
- 不改后端接口。

## 文件归属

允许修改/新增：

- `Simlect-front/Simlect-admin/src/views/setting/AgentMessageList.vue`
- `Simlect-front/Simlect-admin/src/views/mobile/MobileAgentMessage.vue`
- `Simlect-front/Simlect-admin/src/views/setting/AgentMessageDetailDialog.vue`（新，或放 components）
- 对应样式文件（如需要）

禁止修改：

- `src/router/index.js`
- `src/utils/Api.js`
- `src/views/setting/Rag*.vue`
- 商品/用户/品牌页
- 后端任何文件

## 交互要求

桌面端 `AgentMessageList.vue`：

- AI 回复列：
  - 保留截断显示（建议 120 字）。
  - 外包 `el-tooltip`，悬浮显示完整文本；`max-width` 约 480px，`max-height` 约 360px，可滚动。
  - tooltip 内容保留换行；不要渲染未过滤 HTML。
- 操作列：
  - 在删除按钮旁增加“详情”按钮（`OpBtn` 或链接）。
  - 点击打开 `AgentMessageDetailDialog.vue`。
- 详情内容：
  - messageId、userId、状态、bizType、sendTime。
  - userMessage 全文。
  - assistantMessage 全文；若是合法 JSON，格式化 `JSON.stringify(obj, null, 2)`；否则纯文本。
  - bizData 若存在，格式化展示。
  - “复制全文”按钮：复制 userMessage + assistantMessage（含标题分隔）。
  - 长文本区域可滚动，`white-space: pre-wrap`，`word-break: break-word`。
  - 关闭按钮。

移动端 `MobileAgentMessage.vue`：

- 每条消息卡片增加“详情”按钮或整卡点击（不要与删除冲突）。
- 打开同一个详情组件；移动端全屏或底部抽屉。
- 保持现有无限滚动/删除逻辑。

## 组件建议

`AgentMessageDetailDialog.vue`：

- props：`visible`、`row`。
- emits：`update:visible`。
- 使用项目现有 `Dialog`/`Drawer` 组件，或 Element Plus `el-dialog`（与页面风格一致）。
- `assistantMessage` 解析：
  ```js
  const pretty = (raw) => {
    if (!raw) return ''
    try { return JSON.stringify(JSON.parse(raw), null, 2) } catch { return String(raw) }
  }
  ```
- 不对内容使用 `v-html`；用 `<pre>` 文本展示，防 XSS。
- 复制使用 `navigator.clipboard`，失败降级 `document.execCommand('copy')` 或提示手动复制。

## 验收

- 长 AI 回复在桌面端悬浮可看全文，不被列宽截断。
- 点击详情能看到完整 userMessage/assistantMessage/bizData。
- JSON 卡片内容可读。
- 移动端能打开详情并滚动查看。
- 删除、分页、筛选行为不变。
- `npm run build` 零 warning。

## 测试与命令

```powershell
cd Simlect-front\Simlect-admin
npm run build
```

如项目有现成前端测试/检查命令，一并执行；没有则以构建为准。

## Playwright 纯前端测试

共享脚手架已存在：`Simlect-front/Simlect-admin/playwright.config.ts`、`e2e/fixtures.ts`、`e2e/smoke.spec.ts`。不要修改这些共享文件、`package.json` 或 `test:e2e` 脚本。

新增 `Simlect-front/Simlect-admin/e2e/agent-message-detail.spec.ts`：

- `mockAdminSession(page)` 后进入客服记录页。
- mock `loadDataList` 返回一条长 AI 回复（>500 字，含 JSON bizData）。
- hover AI 回复列，断言 tooltip 出现且包含完整文本。
- 点击“详情”，断言弹窗展示完整 userMessage/assistantMessage/bizType/bizData。
- 断言“复制全文”按钮存在；不要依赖系统剪贴板权限，若需要可 mock `navigator.clipboard`。
- 用 `page.setViewportSize({ width: 390, height: 844 })` 打开移动端路由 `/m/more/agent`，mock 同一列表，断言详情可打开。
- 纯前端 mock，不依赖后端。

运行：

```powershell
cd Simlect-front\Simlect-admin
npm run test:e2e -- e2e/agent-message-detail.spec.ts
```

要求通过且无 pageerror。不要用 `**/api/**` 过宽路由。

## Git 与提交

- 只在本分支/worktree 提交。
- UTF-8 无 BOM 提交信息，`git commit -F`。
- 不 push、不 force、不格式化全仓。

## 完成报告

1. 变更文件清单。
2. 桌面/移动交互说明。
3. JSON 格式化/复制实现。
4. 构建结果与 warning 情况。
