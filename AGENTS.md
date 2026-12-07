# Campus Loop（校园闲置互助流转平台）编码与协作约定

1. 技术栈基线：Java 17 + Spring Boot 3.5 + Spring MVC 6.2 + MyBatis 3.5 + MySQL 8.4 + Redis 7.4 + Vue 3 TS + Vite。
2. 分层禁令：严禁跨层调用；Controller 禁止注入 Mapper；Service 禁止调用 Controller；Entity 不写业务逻辑。
3. 统一返回：全部接口返回 `Result<T>{code, msg, data}`；业务异常抛 `BizException(ErrorCode)`，禁止魔法数字。
4. 状态码映射：400(1001/2001~2003/2006~2008/2010/2011/2013)、401(1002/1004)、403(1003/1005)、409(2004/2005/2009/2012/2014~2017)、500(3001/3002)。
5. DTO/VO 隔离：入参用 DTO（JSR-380 校验），出参用脱敏 VO；严禁返回 Entity，严禁回传 `password`/`verifyCode`。
6. SQL 安全：Mapper XML 参数 100% 使用 `#{}`，禁止 `select *`；动态排序经 `SortWhitelist` 校验并附 `id DESC`。
7. 事务与防死锁：多表写/锁物/记分加 `@Transactional(rollbackFor = Exception.class)`；锁两件物品必须按 ID 升序加锁。
8. 安全解锁：释放 `item` 必须带 `WHERE id=? AND status=2 AND lock_kind=? AND lock_ref_id=?`，禁止无归属解锁。
9. 金额与时间：金额统一 `BigDecimal(setScale(2, HALF_UP))`；时间统一 `LocalDateTime(Asia/Shanghai)`。
10. 幂等与乐观锁：直申/消息/邀约/发放带 `requestKey`，积分流水带 `event_key`，报价/改约/发放带 `expectedVersion`/`expectedTotal`。
11. 缓存降级：Redis 读写必须经 `SafeRedisHelper` 捕获异常降级并设 TTL；缓存命中推荐须回库复核 `status=1`。
12. 权限边界：操作人仅取自 `SessionUser`；学生写操作须校验 `auth_status==1`；社团按 `club_id` 隔离；后台双校验 `role=admin`。
13. 契约真源：接口以 `docs/03-设计/03-01_*概要设计_V1.5.docx` 第四章为准，表结构以 `sql/schema.sql`（17 表）为准，改前先 `@` 相关类。
14. 工作区纪律：单会话单模块；未经允许禁止修改公共基类、`sql/schema.sql` 或他人负责模块文件。
15. 上游同步：开工前先 `git fetch origin`，把 `origin/develop` 同步进本地再动共享文件（公共基类、`sql/schema.sql`、`ItemMapper.java/.xml`、`LoginInterceptor`/`CsrfFilter`/`SafeRedisHelper`、`AGENTS.md`）；模块做完尽快合入 `develop`，缩短分叉窗口；合并冲突当场解决，禁止留到最后一次性处理。
