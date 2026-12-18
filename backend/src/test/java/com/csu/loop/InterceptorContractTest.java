package com.csu.loop;

import com.csu.loop.dto.ItemSearchQuery;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.interceptor.CsrfFilter;
import com.csu.loop.interceptor.LoginInterceptor;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.SessionUser;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 登录白名单、CSRF 令牌、分页规范化、权限校验与统一返回契约测试
 * （对齐 DDD V1.5 第三章（一）～（四））。
 */
class InterceptorContractTest {

    // ---------- 登录白名单 ----------

    @Test
    void publicWhitelistShouldMatchDesignDocumentExactly() {
        assertEquals(List.of(
                "/api/login",
                "/api/health",
                "/api/item/search",
                "/api/item/detail",
                "/api/item/recommend",
                "/api/item/hot",
                "/api/item/categories",
                "/api/skill/list",
                "/api/review/list",
                "/api/activity/list",
                "/api/activity/detail",
                "/api/donation/verify"
        ), LoginInterceptor.PUBLIC_API_PATHS, "公开白名单必须与 DDD 第三章（三）逐字一致");

        for (String path : LoginInterceptor.PUBLIC_API_PATHS) {
            assertTrue(LoginInterceptor.isPublicRequest(path), path + " 应放行");
        }
        // X12 扫码验真带路径参数
        assertTrue(LoginInterceptor.isPublicRequest("/api/donation/verify/VT9F82A1"));
        // 带查询串与结尾斜杠都不能绕过白名单判定
        assertTrue(LoginInterceptor.isPublicRequest("/api/item/search?keyword=教材&sort=hot"));
        assertTrue(LoginInterceptor.isPublicRequest("/api/login/"));
        assertTrue(LoginInterceptor.isPublicRequest("/api/health?a=1"));

        // 非 /api 静态路由与 SPA history 回退一律放行
        for (String staticPath : List.of("/", "/index.html", "/assets/index-abc.js", "/favicon.ico",
                "/upload/item/202612/x.jpg", "/item/1027")) {
            assertTrue(LoginInterceptor.isPublicRequest(staticPath), staticPath + " 属静态路由应放行");
        }
    }

    @Test
    void nonWhitelistedApiPathsShouldRequireLogin() {
        for (String path : List.of(
                "/api/logout",
                "/api/user/profile",
                "/api/item/publish",
                "/api/item/my",
                "/api/order/create",
                "/api/donation/list",
                "/api/donation/apply",
                "/api/admin/stats/overview",
                "/api/auth/sendCode",
                "/api/notify/list",
                "/api/item/details",
                "/api/loginHistory")) {
            assertFalse(LoginInterceptor.isPublicRequest(path), path + " 必须登录后才可访问");
        }

        // WebMvcConfig 的排除清单必须与拦截器判定同源
        List<String> patterns = LoginInterceptor.publicApiPathPatterns();
        for (String path : LoginInterceptor.PUBLIC_API_PATHS) {
            assertTrue(patterns.contains(path), "排除清单缺少 " + path);
        }
        assertTrue(patterns.contains("/api/donation/verify/**"), "排除清单缺少验真前缀通配");
    }

    // ---------- CSRF 令牌 ----------

    @Test
    void csrfTokenShouldBeIssuedAndRotatedOnLoginAndSendCode() {
        MockHttpSession session = new MockHttpSession();
        assertNull(session.getAttribute(Const.SESSION_CSRF));
        assertNull(CsrfFilter.ensureToken(null), "无会话不应生成令牌");

        // 首次取用时下发
        String first = CsrfFilter.ensureToken(session);
        assertNotNull(first);
        assertEquals(first, session.getAttribute(Const.SESSION_CSRF));
        assertEquals(first, CsrfFilter.ensureToken(session), "已有令牌不应被无谓刷新");

        // 登录成功 / 发码成功后轮换
        String rotated = CsrfFilter.issueToken(session);
        assertNotEquals(first, rotated, "轮换必须产生新令牌");
        assertEquals(rotated, session.getAttribute(Const.SESSION_CSRF));

        // 轮换后同步写入响应头返回前端
        MockHttpServletResponse response = new MockHttpServletResponse();
        CsrfFilter.attachToken(response, session);
        assertEquals(rotated, response.getHeader(Const.CSRF_HEADER));
        assertEquals("X-CSRF-TOKEN", Const.CSRF_HEADER, "请求头名称必须与前端约定一致");

        // 幂等：重复 attach 不改变令牌
        MockHttpServletResponse second = new MockHttpServletResponse();
        CsrfFilter.attachToken(second, session);
        assertEquals(rotated, second.getHeader(Const.CSRF_HEADER));

        // 无会话时不得抛异常
        assertDoesNotThrow(() -> CsrfFilter.attachToken(new MockHttpServletResponse(), null));
    }

    // ---------- 分页规范化 ----------

    @Test
    void pageQueryShouldNormalizeBounds() {
        PageQuery query = new PageQuery();
        assertEquals(1, query.getNormalizedPage(), "默认页码 1");
        assertEquals(12, query.getNormalizedPageSize(), "默认 pageSize 12");

        query.setPage(0);
        assertEquals(1, query.getNormalizedPage(), "page<1 置 1");
        query.setPage(-5);
        assertEquals(1, query.getNormalizedPage());
        query.setPage(null);
        assertEquals(1, query.getNormalizedPage());
        query.setPage(3);
        assertEquals(3, query.getNormalizedPage());

        query.setPageSize(0);
        assertEquals(12, query.getNormalizedPageSize(), "pageSize<1 回落默认 12");
        query.setPageSize(null);
        assertEquals(12, query.getNormalizedPageSize());
        query.setPageSize(1);
        assertEquals(1, query.getNormalizedPageSize());
        query.setPageSize(100);
        assertEquals(100, query.getNormalizedPageSize(), "上限 100 本身合法");
        query.setPageSize(101);
        assertEquals(100, query.getNormalizedPageSize(), "超 100 截断为 100");
        query.setPageSize(5000);
        assertEquals(100, query.getNormalizedPageSize());
    }

    /** 动态排序只能经 ItemSearchQuery 的白名单取用口拿到 SQL 片段。 */
    @Test
    void itemSearchQueryShouldOnlyExposeWhitelistedOrderBy() {
        ItemSearchQuery query = new ItemSearchQuery();
        assertEquals("i.create_time DESC, i.id DESC", query.resolvedOrderBySql(), "空排序按 latest");

        query.setSort("hot");
        assertEquals("i.view_count DESC, i.id DESC", query.resolvedOrderBySql());
        query.setSort("price_asc");
        assertEquals("i.price ASC, i.id ASC", query.resolvedOrderBySql());

        query.setSort("(SELECT SLEEP(5))");
        BizException ex = assertThrows(BizException.class, query::resolvedOrderBySql);
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        assertEquals(400, ex.getErrorCode().getHttpStatus());
        // 筛选字段本身仍然是纯数据，不需要转义
        query.setKeyword("高等数学'; DROP TABLE item; --");
        query.setCampus("新校区");
        assertEquals("新校区", query.getCampus());
    }

    // ---------- 权限工具 ----------

    @Test
    void permissionUtilShouldEnforceLoginVerifiedStudentAndRole() {
        MockHttpSession session = new MockHttpSession();
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> PermissionUtil.requireLogin(session)).getErrorCode());
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> PermissionUtil.requireLogin(null)).getErrorCode());

        SessionUser verified = new SessionUser(1L, "yjk", "杨家凯", Const.ROLE_STUDENT, "新校区", 1, 1);
        session.setAttribute(Const.SESSION_USER, verified);
        assertSame(verified, PermissionUtil.requireLogin(session));
        assertSame(verified, PermissionUtil.requireVerifiedStudent(session), "已认证学生应通过");

        session.setAttribute(Const.SESSION_USER,
                new SessionUser(2L, "off", "停用", Const.ROLE_STUDENT, "新校区", 1, 0));
        assertEquals(ErrorCode.ACCOUNT_DISABLED,
                assertThrows(BizException.class, () -> PermissionUtil.requireLogin(session)).getErrorCode());

        session.setAttribute(Const.SESSION_USER,
                new SessionUser(3L, "un", "未认证", Const.ROLE_STUDENT, "新校区", 0, 1));
        BizException notVerified =
                assertThrows(BizException.class, () -> PermissionUtil.requireVerifiedStudent(session));
        assertEquals(ErrorCode.FORBIDDEN, notVerified.getErrorCode());
        assertEquals(403, notVerified.getErrorCode().getHttpStatus());

        session.setAttribute(Const.SESSION_USER,
                new SessionUser(4L, "club01", "爱心社", Const.ROLE_CLUB, "新校区", 1, 1));
        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BizException.class, () -> PermissionUtil.requireVerifiedStudent(session))
                        .getErrorCode(), "社团账号不得通过学生专属写操作校验");

        PermissionUtil.checkRole(new SessionUser(5L, "admin", "管理员", Const.ROLE_ADMIN, "新校区", 1, 1),
                Const.ROLE_ADMIN);
        PermissionUtil.checkRole(verified, Const.ROLE_STUDENT);
        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BizException.class,
                        () -> PermissionUtil.checkRole(verified, Const.ROLE_ADMIN)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BizException.class, () -> PermissionUtil.checkRole(null, Const.ROLE_ADMIN))
                        .getErrorCode());
    }

    // ---------- 统一返回 ----------

    @Test
    void resultShouldCarryCodeMsgData() {
        Result<String> ok = Result.ok("payload");
        assertEquals(0, ok.getCode());
        assertEquals("ok", ok.getMsg());
        assertEquals("payload", ok.getData());

        Result<Void> empty = Result.ok();
        assertEquals(0, empty.getCode());
        assertNull(empty.getData());

        Result<Void> failed = Result.fail(ErrorCode.ITEM_LOCKED);
        assertEquals(2004, failed.getCode());
        assertEquals(ErrorCode.ITEM_LOCKED.getDefaultMsg(), failed.getMsg());
        assertNull(failed.getData());

        assertEquals("标题不能为空", Result.fail(ErrorCode.PARAM_ERROR, "标题不能为空").getMsg());
        assertEquals(ErrorCode.PARAM_ERROR.getDefaultMsg(),
                Result.fail(ErrorCode.PARAM_ERROR, "   ").getMsg(), "空白自定义提示应回落默认提示");
        assertEquals(ErrorCode.PARAM_ERROR.getDefaultMsg(),
                Result.fail(ErrorCode.PARAM_ERROR, null).getMsg());
    }

    @Test
    void businessExceptionShouldDefaultToErrorCodeMessage() {
        BizException bare = new BizException(ErrorCode.VERIFY_CODE_INVALID);
        assertEquals(ErrorCode.VERIFY_CODE_INVALID, bare.getErrorCode());
        assertEquals(ErrorCode.VERIFY_CODE_INVALID.getDefaultMsg(), bare.getMessage());

        BizException custom = new BizException(ErrorCode.STATUS_NOT_ALLOWED, "服务未确认前不可预约面交");
        assertEquals("服务未确认前不可预约面交", custom.getMessage());
        assertEquals(409, custom.getErrorCode().getHttpStatus());

        assertNotNull(ErrorCode.SYSTEM_ERROR.getDefaultMsg());
    }
}
