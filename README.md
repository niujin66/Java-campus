# 校园闲置互助流转平台（Campus Loop）

> 架构基线：`Vue 3 + TypeScript + Vite + Tailwind CSS v4` ｜ `Java 17 + Spring Boot 3.5.x + Spring MVC 6.2 + MyBatis 3.5` ｜ `MySQL 8.4 LTS + Redis 7.4`

## 1. 仓库标准化目录结构

- `AGENTS.md`：DeepSeek Harness 自动读取的编码与契约红线（≤60 行）
- `sql/`：数据库建表脚本 `schema.sql`（17 张表）、可重入初始化数据 `data.sql` 与演示数据增强脚本 `demo-data.sql`（均同步于 `backend/src/main/resources/sql/`）
- `backend/`：Spring Boot 3.5 + MyBatis 3.5 后端工程（内置 `mvnw.cmd` / `mvnw` 与阿里云镜像配置，Maven 可执行 JAR 交付）
- `frontend/`：Vue 3 + TypeScript + Vite 前端工程（含 V3.0 暖调 `tokens.css`、Axios/Pinia/20 路由契约与 Vitest 测试）
- `docs/`：严格遵循《08 校园闲置互助流转平台_产出物清单》编号与归档目录规范：
  - `docs/00_产出物汇总总表.md`：全过程 46 项产出物状态总表
  - `docs/01-立项/`：立项书定稿（`01-01`）
  - `docs/02-需求/`：项目开发文档说明书（`02-01`）
  - `docs/03-设计/`：概要设计（`03-01`）、数据库脚本（`03-02`）、UI 设计稿与规范（`03-04`）、详细设计 DDD（`03-05`）
  - `docs/04-实现/`：实现总览与项目说明（`04-00`）、代码评审记录（`04-06`）、联调自测记录（`04-07`）、版本变更日志（`04-08`）
  - `docs/05-测试/`：测试与验收目录（阶段五产出物）
  - `docs/06-交付/`：交付与运维目录（阶段六产出物）
  - `docs/07-管理/`：仓库分支规范（`07-01`）、开发规范（`07-02`）、AI 辅助开发记录（`07-03`）、Harness 提示词手册（`07-04`）

## 2. 数据库初始化

目标库：`campus_loop`，字符集 `utf8mb4`、排序规则 `utf8mb4_0900_ai_ci`，事务隔离级别 `READ COMMITTED`。
`sql/schema.sql`、`sql/data.sql` 与本模块新增的 `sql/demo-data.sql` 均可重复执行：schema 会先重建 17 张表；data 与 demo-data 全部使用 `INSERT ... ON DUPLICATE KEY UPDATE` / `INSERT IGNORE`（demo-data 末尾的 `stat_daily` 回填也是覆盖写），重复执行不报错：

```powershell
# 1）建库 + 17 张表（可重入：会先删除这 17 张表再按 DDD V1.5 第五章重建）
cmd /c "mysql -uroot -p < sql\schema.sql"
# 2）初始化演示数据（6 个演示账号、8 大一级分类 + 8 个二级分类、2 条演示集市活动）
cmd /c "mysql -uroot -p < sql\data.sql"
# 3）可选：导入答辩演示增强数据（在售物品、已完成订单、信用流水、待审申请、活动与 stat_daily 回填）
cmd /c "mysql -uroot -p < sql\demo-data.sql"
# 4）事务隔离级别持久化为 READ COMMITTED（执行一次即可，需 SYSTEM_VARIABLES_ADMIN 权限）
mysql -uroot -p -e "SET PERSIST transaction_isolation = 'READ-COMMITTED';"
```

> `demo-data.sql` 全部日期相对执行当天生成，反复执行不报错；统计看板依赖的 `stat_daily` 会按
> 与定时任务相同的口径回填最近 31 天，导入后即可在 `/admin/stats` 看到近 7 天 / 近 30 天数据。

> Windows 下 mysql 客户端默认字符集为 `gbk`，三份脚本已在文件头声明 `SET NAMES utf8mb4`；
> 若自行拼装导入命令，请勿省略该语句，否则中文会报 `ERROR 1406 Data too long for column 'real_name'`。
> Linux/macOS 可直接使用 `mysql -uroot -p < sql/schema.sql`；表结构真源为 `sql/schema.sql`（17 张表）。

初始演示账号（密码统一为 `123456`）：`admin`、`club01`～`club03`、`student01`～`student02`；
执行 `demo-data.sql` 后还会增加 `demo_student03`～`demo_student06`（已认证）与 `demo_verify01`、`demo_verify02`（待人工核对）。
验收口径：`SHOW TABLES` 返回 17 张表；`SELECT COUNT(*) FROM category WHERE parent_id = 0` 为 8。

## 3. 本地开发启动（前后端分离联调）

1. 复制 `backend/src/main/resources/application-dev.yml.example` 为 `application-dev.yml` 并填写本机 MySQL/Redis 密码。
2. 启动前端开发服务器（端口 `5173`，自动将 `/api` 与 `/upload` 代理至 `127.0.0.1:8080`）：
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
3. 启动后端服务（端口 `8080`，Windows 下可直接使用内置 Maven Wrapper）：
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
   ```
4. 验证探活接口：`GET http://127.0.0.1:8080/api/health` 返回 `{"code":0,"msg":"ok",...}`。

## 4. 同源可执行 JAR 构建与运行

```powershell
# 1）构建前端静态产物到 frontend/dist
cd frontend
npm test
npm run build

# 2）打包后端（Maven 自动拷贝 ../frontend/dist 至 static 并产出可执行 JAR）
cd ..\backend
.\mvnw.cmd clean package

# 3）启动同源应用
java -jar target\campus-loop-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=dev
```

## 5. Git 分支与协作规范

详见 `docs/07-管理/07-01_校园闲置互助流转平台_仓库与分支规范_V1.0.md`：
- `main`：演示发布分支（禁止直接 push）。
- `develop`：日常集成分支。
- `feature/<模块名>`：按模块拉取开发，合入 `develop` 前须通过测试与交叉评审。
