# P3 执行提示词：需求5 商品品牌字段与筛选数据

## 角色

你是执行 AI-3，负责需求 5 的后端数据面：商品品牌字段、品牌回填脚本、品牌复核页、ES/RAG 品牌 metadata、商品内部筛选接口和库存批量查询。你不负责 Agent 的自然语言筛选项提取，那部分由 P4 完成。

## 开始前必读

1. 读取 `tasks/v1.0/T1_需求概括.md`，重点第 3、4.5、5、6.3、7、8、9 节。
2. 读取当前代码：
   - `Simlect-backend/Simlect-product` 的 `ProductInfo`、`ProductInfoQuery`、`ProductInfoMapper.xml`、`ProductInfoServiceImpl`、`ProductAgentInternalController`、`ProductInfoDTO`、`ProductSearchIndexVO`、`ProductRagIndexVO`
   - `Simlect-backend/Simlect-search` 的 `RabbitMQRagListenerComponent`（只改商品 RAG metadata 部分）、`EsSearchComponent`
   - `Simlect-backend/Simlect-stock` 的 `StockInternalController`、`SkuStockService`
   - `Simlect-front/Simlect-admin/src/views/product/**`、`src/router/index.js`、`src/utils/Api.js`
3. 不要调用 `audreator-req-fast` 技能；不要做需求分析，只执行本提示词。

## 工作区

- 分支：`feat/product-brand-filter`
- worktree：`D:\Simlect-AI-Mall-wt\p3-brand`
- 基线：`integration/base`

## 目标

- `product_info` 新增 `brand`、`brand_status`。
- ES `simlect-index` 和 RAG metadata 带品牌。
- 商品内部搜索接口支持价格/品牌/分类/库存/排序。
- 存量品牌用 LLM 抽取脚本回填为“待复核”，管理员复核后才参与筛选。
- 管理端商品编辑支持品牌，新增品牌复核页。

## 文件归属

允许修改/新增：

- `Simlect-backend/Simlect-product/**`
- `Simlect-backend/Simlect-stock/**`（只加批量库存查询）
- `Simlect-backend/Simlect-search/src/main/java/com/simlect/component/RabbitMQRagListenerComponent.java`（只改商品 RAG metadata；不要动 FAQ/知识分片逻辑）
- `Simlect-backend/Simlect-search/src/main/java/com/simlect/component/EsSearchComponent.java`（如需品牌参数）
- `Simlect-backend/Simlect-agent/tools/backfill_product_brand.py`（新文件；独立脚本）
- `sql/23_product_brand.sql`
- `Simlect-front/Simlect-admin/src/views/product/**`
- `Simlect-front/Simlect-admin/src/router/index.js`（只加品牌复核路由）
- `Simlect-front/Simlect-admin/src/utils/Api.js`（只加品牌条目）

禁止修改：

- `Simlect-backend/Simlect-agent/app/**`（除 `tools/backfill_product_brand.py` 新文件）
- `Simlect-backend/Simlect-user/**`、`Simlect-order/**`
- `Simlect-search` 的 RAG 文档导入控制器/队列（P1）；`SearchAgentInternalController`（P2）
- `Simlect-front/Simlect-admin` 的 RAG 页面（P1）、客服记录页面（P6）、用户画像页面（P2）
- `Simlect-front/Simlect-web/**`

## 数据模型

`sql/23_product_brand.sql`：

```sql
USE simlect_product;

ALTER TABLE product_info
  ADD COLUMN brand VARCHAR(64) NULL COMMENT '品牌',
  ADD COLUMN brand_status TINYINT NOT NULL DEFAULT 0
    COMMENT '0未设置 1待复核 2已通过 3已驳回';

CREATE INDEX idx_product_brand_status ON product_info (brand_status);
CREATE INDEX idx_product_brand ON product_info (brand);
```

状态规则：

- 0 未设置：不参与品牌筛选。
- 1 待复核：不参与硬筛选。
- 2 已通过：参与硬筛选。
- 3 已驳回：不参与硬筛选，管理员可重新编辑。

管理端手工填写品牌并保存时，直接置 `brand_status=2`；清空品牌置 0。

## 商品与索引

- `ProductInfo` 增加 brand、brandStatus 字段与 getter/setter。
- `ProductInfoQuery` 增加 brand、brandStatus、minPrice/maxPrice（如现有查询不支持）。
- `ProductInfoMapper.xml` 增加对应查询条件、插入/更新字段、品牌复核分页查询。
- `ProductSearchIndexVO` 增加 brand；`ProductInfoDTO` 增加 `@Field(type=Keyword) private String brand;`。
- `ProductInfoServiceImpl.saveProduct` 写入/更新 brand；`writeProductInfo2ES` 同步。
- `ProductRagIndexVO` 增加 brand、categoryId、minPrice、maxPrice；`RabbitMQRagListenerComponent.save2vectorDB4Product` 在基础文档和 SKU 文档 metadata 增加 brand/categoryId/minPrice/maxPrice。
- 只对 `brand_status=2` 的商品把 brand 写入 ES/RAG metadata；待复核品牌写空，避免误筛。商品名/详情仍可展示待复核品牌（仅后台）。

## 商品内部接口

扩展 `ProductAgentInternalController`：

- `POST /internal/product/agent/searchOnSale`
  - 新增 body 字段：`minPrice`、`maxPrice`、`brand`、`categoryId`、`inStock`、`sort`
  - `brand` 只匹配 `brand_status=2`
  - `sort`：`sales`（total_sale desc）、`priceAsc`、`priceDesc`、`newest`
  - `inStock` 通过 stock 内部批量接口过滤
- `POST /internal/product/agent/getDetail`
  - 保留现有 SKU/propertyValues；为每个 SKU 补 `stock`（调用 stock 内部接口）
- `POST /internal/product/agent/listMissingBrand`（新）
  - 分页返回 `brand_status=0` 且 brand 为空的商品：productId、productName、productDesc、propertyValues（用于抽取）
- `POST /internal/product/agent/updateBrand`（新）
  - body：`productId`、`brand`、`brandStatus`、`source`
  - 只允许脚本/内部调用；校验 productId 存在
- `POST /internal/product/agent/brands`（新）
  - 返回 `brand_status=2` 的去重品牌列表，供 Agent 构建品牌词典/筛选项
- `POST /internal/product/agent/categories`（新）
  - 返回分类 ID/名称/父 ID 列表，供 Agent 构建分类词典/筛选项

## 库存批量接口

在 `Simlect-stock` 增加：

- `POST /internal/stock/batchGet`
  - body：`{productIds: [...]}` 或 `{items:[{productId, propertyValueIdHash}]}`
  - 返回每个商品的可用总库存（sku_stock 求和）
  - 限制最多 50 个商品

用于 `inStock` 过滤和商品详情 SKU 库存。

## 品牌回填脚本

新增 `Simlect-backend/Simlect-agent/tools/backfill_product_brand.py`：

- 独立 CLI，不进入 Agent 运行时。
- 读取 `JAVA_WEB_URL`、`SIMLECT_INTERNAL_TOKEN`、`LLM_*`；可选 `PRODUCT_BRAND_LLM_MODEL`。
- 流程：
  1. 分页调 `/internal/product/agent/listMissingBrand`
  2. 对每个商品构造 prompt：只根据商品名/描述/属性抽取品牌；无法判断返回空
  3. 输出 JSON：`{"brand":"...","confidence":0.0}`
  4. confidence >= 0.6 且 brand 非空 -> `/internal/product/agent/updateBrand`，`brandStatus=1`，`source=llm`
  5. 失败重试有限次数；支持 `--dry-run`、`--limit`、`--sleep`
- 不直接连数据库；不修改 Agent 运行配置。
- 幂等：已 `brand_status=1/2/3` 的商品跳过；重复跑不会重复写。

## 管理端

商品编辑 `ProductEdit.vue`：

- 增加“品牌”输入；保存时带 brand。
- 品牌为空时不阻塞保存。

商品列表 `ProductList.vue`：

- 增加品牌列；可显示“待复核”标记。

新增品牌复核页 `views/product/BrandReview.vue`：

- 列表：商品名、当前品牌、建议品牌、状态、更新时间。
- 操作：通过、修改后通过、驳回。
- 支持批量通过。
- 路由 `/product/brandReview`，管理端导航加入口。
- 只处理 `brand_status=1`；通过后置 2，驳回置 3。

`Api.js` 只加品牌复核/商品品牌相关条目。

## 验收

- 新商品手工填品牌后，ES/RAG metadata 有 brand，筛选可命中。
- 待复核品牌不参与筛选，复核通过后参与。
- 品牌回填脚本可分批运行、可 dry-run、可中断续跑。
- 内部搜索支持价格/品牌/分类/库存/排序。
- 商品详情 SKU 带库存。
- 现有商品列表/编辑/搜索不回归。
- 前端构建零 warning。

## 测试与命令

```powershell
mvn -q -pl Simlect-common,Simlect-product,Simlect-stock,Simlect-search -am test
mvn -q -pl Simlect-product,Simlect-stock,Simlect-search -am package -DskipTests
```

脚本 dry-run：

```powershell
cd Simlect-backend\Simlect-agent
.\.venv\Scripts\python.exe tools\backfill_product_brand.py --dry-run --limit 10
```

前端：

```powershell
cd Simlect-front\Simlect-admin
npm run build
```

测试覆盖：品牌状态流转、ES/RAG metadata、内部搜索筛选、库存批量、脚本 dry-run/幂等、管理端复核。

## 契约输出（必须报告）

- `brand_status` 语义与筛选规则
- ES/RAG metadata 字段名
- `searchOnSale` 新增参数与排序枚举
- 库存批量接口字段
- 回填脚本参数与幂等策略
- 给 P4 的说明：ES 直接查询可用 `brand` 字段；RAG metadata 有 `brand/categoryId/minPrice/maxPrice`；待复核品牌为空

## Playwright 纯前端测试

共享脚手架已存在：`Simlect-front/Simlect-admin/playwright.config.ts`、`e2e/fixtures.ts`、`e2e/smoke.spec.ts`。不要修改这些共享文件、`package.json` 或 `test:e2e` 脚本。

新增 `Simlect-front/Simlect-admin/e2e/brand-review.spec.ts`：

- `mockAdminSession(page)` 后进入品牌复核页。
- mock 待复核列表、通过、驳回接口。
- 断言列表展示商品名/建议品牌/状态。
- 点击通过/修改后通过，断言状态变化和成功提示；点击驳回，断言状态变化。
- 可补一个商品编辑页品牌输入的前端用例（mock 商品详情/保存）。
- 纯前端 mock，不依赖 Java/MySQL/Redis/ES。

运行：

```powershell
cd Simlect-front\Simlect-admin
npm run test:e2e -- e2e/brand-review.spec.ts
```

要求通过且无 pageerror。不要用 `**/api/**` 过宽路由。

## Git 与提交

- 只在本分支/worktree 提交。
- UTF-8 无 BOM 提交信息，`git commit -F`。
- 不 push、不 force、不格式化全仓。

## 完成报告

1. 变更文件清单。
2. SQL/索引变更。
3. 品牌状态与筛选规则。
4. 脚本使用方式与结果。
5. 测试命令与结果。
6. warning 情况。
7. P4 契约注意事项。
