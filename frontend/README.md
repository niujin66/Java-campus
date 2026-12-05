# Campus Loop · 前端工程（Vue 3 + TypeScript + Vite）

本目录为「校园闲置互助流转平台」前端工程，与 `../backend` 协同运行：开发期通过 Vite 代理访问 `/api` 与 `/upload`，生产打包时由 `backend/pom.xml` 自动将 `dist/` 嵌入可执行 JAR 的 `static/` 目录实现同源发布。

## 本地运行与测试

环境要求：Node.js 20.19+ 与 npm。

```powershell
npm install
npm run dev
```

检查与构建命令：

```powershell
npm test
npm run build
```

## 目录说明

| 位置 | 说明 |
| --- | --- |
| `src/api/http.ts` | Axios 统一请求封装（自动携带 `withCredentials`、`X-CSRF-TOKEN` 与业务码拦截） |
| `src/stores/auth.ts` | Pinia 用户会话与三角色权限状态 Store |
| `src/router/routes.ts` | 对齐《概要设计 V1.5》的 01～20 页面路由表契约与守卫 |
| `src/styles/tokens.css` | Claude 暖调编辑风 Design System V3.0 CSS 变量 |
| `src/styles/refinement.css` & `messages.css` | 页面与独立消息中心布局样式 |
| `src/components/` & `src/views/` | 公共头部、商品卡与核心业务页面组件 |
| `tests/` | Vitest 单元与布局契约测试（15 条） |

## 联调说明

- 接口路径、状态码、DTO/VO 结构严格以 `../docs/03-设计/03-01_校园闲置互助流转平台_需求开发概要设计_V1.5.docx` 第四章为准。
- 会话模块对接 `B32～B34`、`X08～X09`，报价接受、物品锁占用与预约核销均以服务端事务结果为准。
