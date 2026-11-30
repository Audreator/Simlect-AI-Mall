# Simlect-web（C 端）

前端通过 `/api` 访问后端，微服务版由 8080 Gateway 统一转发。Agent 默认 7050，开发代理把 `/api/agent` 和 `/ws` 指向 Agent，Gateway 也可以转发这两个路径。

| 服务 | 端口 |
| --- | --- |
| Gateway | 8080 |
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

开发前先按仓库根目录 README 启动 Gateway、各域服务和 Agent。

## 构建

```bash
npm run build
```

构建前会生成 PWA 图标和启动图，然后执行 vue-tsc 类型检查和 vite 构建，产物在 dist。`npm run preview` 可以本地预览构建结果。

## 生产

Nginx 示例在 `deploy/nginx.simlect.conf.example`。静态文件放到示例里的目录，`/api/` 和 `/admin-api/` 转发到 8080，`/ws/` 转发到 8080 Gateway。
