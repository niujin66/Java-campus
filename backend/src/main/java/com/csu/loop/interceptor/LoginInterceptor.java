package com.csu.loop.interceptor;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.SessionUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * /api 登录与账号状态拦截器。
 *
 * <p>职责一（登录模块）：逐请求用 {@link LoginService#refresh(Long)} 复核账号状态与认证进度，
 * 停用账号立即作废会话；后台路径强校验 admin；学生写操作强校验已认证。
 *
 * <p>职责二（公共底座）：公开白名单是本类的<b>唯一真源</b>（对齐 DDD V1.5 第三章（三）），
 * {@link com.csu.loop.config.WebMvcConfig} 直接引用 {@link #publicApiPathPatterns()} 生成排除清单，
 * 因此拦截器内的判定与 Spring MVC 的排除规则不可能发生漂移；{@code preHandle} 再做一次
 * {@link #isPublicRequest(String)} 短路作为纵深防御。
 *
 * <p>除白名单外，所有非 {@code /api} 请求（Vue 静态资源与 history 路由回退）一律放行，
 * 由 {@code SpaForwardController} 负责转发。
 */
@Component
public class LoginInterceptor implements HandlerInterceptor {

    /** 公开精确路径白名单。 */
    public static final List<String> PUBLIC_API_PATHS = List.of(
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
    );

    /** 公开前缀白名单（带路径参数的公开接口，X12 扫码验真）。 */
    public static final List<String> PUBLIC_API_PREFIXES = List.of(
            "/api/donation/verify/"
    );

    /** API 前缀，其余路径视为前端静态资源与 SPA 路由回退。 */
    private static final String API_PREFIX = "/api";

    /** 未认证学生仍可访问的身份类只读接口。 */
    private static final Set<String> UNVERIFIED_STUDENT_READS = Set.of(
            "/api/auth/session", "/api/user/profile", "/api/credit/log", "/api/credit/policy");
    /** 未认证学生仍可访问的身份类写接口（退出登录、发码、核验）。 */
    private static final Set<String> UNVERIFIED_STUDENT_WRITES = Set.of(
            "/api/logout", "/api/auth/code", "/api/auth/verify");

    private final ObjectMapper objectMapper;
    private final LoginService loginService;

    public LoginInterceptor(ObjectMapper objectMapper, LoginService loginService) {
        this.objectMapper = objectMapper;
        this.loginService = loginService;
    }

    /**
     * 是否属于公开请求：非 /api 静态路由，或命中公开白名单。
     */
    public static boolean isPublicRequest(String requestUri) {
        if (requestUri == null || requestUri.isEmpty()) {
            return true;
        }
        if (!requestUri.startsWith(API_PREFIX)) {
            return true;
        }
        String uri = normalize(requestUri);
        for (String prefix : PUBLIC_API_PREFIXES) {
            if (uri.startsWith(prefix)) {
                return true;
            }
        }
        return PUBLIC_API_PATHS.contains(uri);
    }

    /**
     * 供 WebMvcConfig 使用的排除清单：精确白名单 + 前缀通配，保证与本类判定一致。
     */
    public static List<String> publicApiPathPatterns() {
        List<String> patterns = new ArrayList<>(PUBLIC_API_PATHS);
        patterns.addAll(PUBLIC_API_PREFIXES.stream().map(p -> p + "**").toList());
        return List.copyOf(patterns);
    }

    /** 去掉查询串与结尾斜杠，避免 /api/login/ 绕过白名单。 */
    private static String normalize(String uri) {
        String path = uri;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        if (isPublicRequest(path)) {
            return true;
        }
        HttpSession session = request.getSession(false);
        SessionUser user = session == null ? null : (SessionUser) session.getAttribute(Const.SESSION_USER);
        if (user == null) {
            writeError(response, ErrorCode.UNAUTHORIZED);
            return false;
        }
        AuthenticatedAccount refreshed;
        try {
            refreshed = loginService.refresh(user.getUserId());
        } catch (BizException ex) {
            session.invalidate();
            writeError(response, ex.getErrorCode());
            return false;
        }
        SessionUser principal = refreshed.principal();
        session.setAttribute(Const.SESSION_USER, principal);
        request.setAttribute(LoginService.REQUEST_ACCOUNT, refreshed);

        if (path.startsWith("/api/admin/")) {
            PermissionUtil.checkRole(principal, Const.ROLE_ADMIN);
        }
        if (Const.ROLE_STUDENT.equals(principal.getRole()) && !isIdentityOperation(request.getMethod(), path)) {
            PermissionUtil.requireVerifiedStudent(session);
        }
        return true;
    }

    private static boolean isIdentityOperation(String method, String path) {
        return switch (method) {
            case "GET", "HEAD" -> UNVERIFIED_STUDENT_READS.contains(path);
            case "POST" -> UNVERIFIED_STUDENT_WRITES.contains(path);
            default -> false;
        };
    }

    private void writeError(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.getHttpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(code)));
    }
}
