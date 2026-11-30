# Simlect-web（C 端）

前端通过 `/api` 访问后端。单体版由 8080 单体服务处理，微服务版由 8080 Gateway 转发，两种版本的接口路径一致。Agent 默认 7050，开发代理把 `/api/agent` 和 `/ws` 指向 Agent，单体版的 Nginx 也直接把这两个路径转发到 Agent。

| 服务 | 端口 |
| --- | --- |
| 电商单体（微服务版为 Gateway） | 8080 |
| Python Agent | 7050 |

## 开发

```bash
npm install
npm run dev
```

默认访问 http://127.0.0.1:6001。代理参数可以在环境变量里覆盖：

- `VITE_DEV_PORT`，默认 6001
- `VITE_API_PROXY_TARGET`，默认 http://localhost:8080
- `VITE_AGENT_PROXY_TARGET`，默认 http://localhost:7050
- `VITE_WS_PROXY_TARGET`，默认 ws://localhost:7050

单体版可以在仓库根目录执行 `deploy/start-monolith.ps1 -StartFrontend`，一次启动后端、Agent、MCP 和双端前端。

## 构建

```bash
npm run build
```

构建前会生成 PWA 图标和启动图，然后执行 vue-tsc 类型检查和 vite 构建，产物在 dist。`npm run preview` 可以本地预览构建结果。

## 生产

Nginx 示例在 `deploy/monolith/nginx.simlect-monolith.conf.example`。静态文件放到示例里的目录，`/api/` 和 `/admin-api/` 转发到 8080，`/api/agent/` 和 `/ws` 转发到 7050。
