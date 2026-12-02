package com.csu.loop.interceptor;

import com.csu.loop.exception.ErrorCode;
import com.csu.loop.util.Const;
import com.csu.loop.util.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;

/**
 * 已登录写请求 CSRF 令牌校验过滤器
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class CsrfFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");

    private final ObjectMapper objectMapper;

    public CsrfFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String uri = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        String method = request.getMethod();

        if (!uri.startsWith("/api/") || "/api/login".equals(uri) || !WRITE_METHODS.contains(method.toUpperCase())) {
            filterChain.doFilter(request, response);
            return;
        }

        HttpSession session = request.getSession(false);
        // 未登录态由后续 LoginInterceptor 返回 401(1002)
        if (session == null || session.getAttribute(Const.SESSION_USER) == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String sessionToken = (String) session.getAttribute(Const.SESSION_CSRF);
        String headerToken = request.getHeader(Const.CSRF_HEADER);
        if (sessionToken == null || !Objects.equals(sessionToken, headerToken)) {
            response.setStatus(ErrorCode.FORBIDDEN.getHttpStatus());
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(
                    Result.fail(ErrorCode.FORBIDDEN, "CSRF 校验失败，请刷新页面后重试")));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
