# 校园闲置互助流转平台（Campus Loop · 中南蓝集）

> 架构基线：`Vue 3 + TypeScript + Vite + Tailwind CSS v4` ｜ `Java 17 + Spring Boot 3.5.x + Spring MVC 6.2 + MyBatis 3.5` ｜ `MySQL 8.4 LTS + Redis 7.4`

## 1. 目录结构

- `AGENTS.md`：DeepSeek Harness 自动读取的编码与契约红线（≤60 行）
- `docs/`：冻结版数据库建表脚本 `schema.sql`（17 张表）与 `DESIGN_SYSTEM.md`（V3.0）
- `backend/`：Spring Boot 3.5 + MyBatis 3.5 后端工程（内置 `mvnw.cmd` / `mvnw`，Maven 可执行 JAR 交付）
- `frontend/`：Vue 3 + TypeScript + Vite 前端工程（迁移自 `csu-campus-loop-ui`，含暖调样式与组件测试）

## 2. 本地开发启动（前后端分离联调）

1. 启动前端开发服务器（端口 `5173`，自动将 `/api` 与 `/upload` 代理至 `127.0.0.1:8080`）：
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
2. 启动后端服务（端口 `8080`，Windows 下可直接使用内置 Maven Wrapper）：
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
3. 验证探活接口：`GET http://127.0.0.1:8080/api/health` 返回 `{"code":0,"msg":"ok",...}`。

## 3. 同源可执行 JAR 构建与运行

```powershell
# 1）构建前端静态产物到 frontend/dist
cd frontend
npm test
npm run build

# 2）打包后端（Maven 自动拷贝 ../frontend/dist 至 static 并产出可执行 JAR）
cd ..\backend
.\mvnw.cmd clean package

# 3）启动同源应用
java -jar target\campus-loop-backend-0.1.0-SNAPSHOT.jar
```

## 4. Git 分支与协作规范

- `main`：可发布演示版本分支（仅由组长合并验证通过的集成版）。
- `develop`：日常集成分支。
- `feature/<模块名>`：四人按提示词手册切出的独立开发分支，合入 `develop` 前须完成交叉代码评审与验收清单自测。
