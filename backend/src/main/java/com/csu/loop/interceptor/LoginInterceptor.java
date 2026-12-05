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
import java.util.Set;

/**
 * /api 登录与账号状态拦截器（放行清单在 WebMvcConfig 中集中配置）
 */
@Component
public class LoginInterceptor implements HandlerInterceptor {

    private static final Set<String> UNVERIFIED_STUDENT_READS = Set.of(
            "/api/auth/session", "/api/auth/code", "/api/user/profile", "/api/credit/log", "/api/credit/policy");
    private static final Set<String> UNVERIFIED_STUDENT_WRITES = Set.of(
            "/api/logout", "/api/auth/code", "/api/auth/verify");

    private final ObjectMapper objectMapper;
    private final LoginService loginService;

    public LoginInterceptor(ObjectMapper objectMapper, LoginService loginService) {
        this.objectMapper = objectMapper;
        this.loginService = loginService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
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

        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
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
