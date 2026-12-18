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
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;

/**
 * 已登录写请求 CSRF 令牌校验过滤器（对齐 DDD V1.5 第三章（三））。
 *
 * <p>规则：仅对 <b>已登录</b> 会话的 POST/PUT/DELETE/PATCH 校验 {@code X-CSRF-TOKEN}；
 * 未登录写请求交后续 {@link LoginInterceptor} 统一返回 401(1002)；
 * {@code POST /api/login} 尚无可校验的会话，直接放行。
 *
 * <p>令牌下发契约：
 * <ul>
 *   <li>过滤器在请求处理前，对<b>已持有令牌</b>的会话统一以响应头 {@code X-CSRF-TOKEN} 回传当前令牌，
 *       前端存入内存并在后续写请求回填；</li>
 *   <li>登录成功（{@code POST /api/login}）与发码成功（{@code POST /api/auth/sendCode}）后，
 *       控制器调用 {@link #issueToken(HttpSession)} <b>轮换</b>令牌，再调用
 *       {@link #attachToken(HttpServletResponse, HttpSession)}（或把令牌放进响应体）同步返回给前端。</li>
 * </ul>
 * 之所以由控制器负责回传轮换后的新令牌，是因为令牌在请求处理<em>过程中</em>才重新生成，
 * 而过滤器只能在校验前回传请求开始时的旧值。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class CsrfFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");

    private static final String LOGIN_URI = "/api/login";
    private static final String API_PREFIX = "/api";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ObjectMapper objectMapper;

    public CsrfFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 生成并写入会话 CSRF 令牌（<b>轮换</b>语义），返回新令牌。
     * 登录成功、发码成功后由控制器调用，随后须用 {@link #attachToken} 或响应体把新令牌返回前端。
     */
    public static String issueToken(HttpSession session) {
        byte[] buf = new byte[32];
        RANDOM.nextBytes(buf);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        session.setAttribute(Const.SESSION_CSRF, token);
        return token;
    }

    /**
     * 保证会话已有令牌（缺失才生成），返回当前令牌；无会话返回 {@code null}。
     */
    public static String ensureToken(HttpSession session) {
        if (session == null) {
            return null;
        }
        String token = (String) session.getAttribute(Const.SESSION_CSRF);
        return token != null ? token : issueToken(session);
    }

    /**
     * 把当前令牌写入响应头 {@code X-CSRF-TOKEN}（响应已提交则忽略）。
     * 控制器在轮换令牌后调用，即可把新令牌同步返回前端。
     */
    public static void attachToken(HttpServletResponse response, HttpSession session) {
        String token = ensureToken(session);
        if (token != null && response != null && !response.isCommitted()) {
            response.setHeader(Const.CSRF_HEADER, token);
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String uri = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        String method = request.getMethod();

        if (!uri.startsWith(API_PREFIX) || LOGIN_URI.equals(uri) || !WRITE_METHODS.contains(method.toUpperCase())) {
            // 非写请求仍要保证已登录前端拿到令牌
            attachToken(response, request.getSession(false));
            filterChain.doFilter(request, response);
            return;
        }

        HttpSession session = request.getSession(false);
        // 未登录态由后续 LoginInterceptor 返回 401(1002)
        if (session == null || session.getAttribute(Const.SESSION_USER) == null) {
            attachToken(response, session);
            filterChain.doFilter(request, response);
            return;
        }

        String sessionToken = ensureToken(session);
        String headerToken = request.getHeader(Const.CSRF_HEADER);
        if (!matches(sessionToken, headerToken)) {
            attachToken(response, session);
            response.setStatus(ErrorCode.FORBIDDEN.getHttpStatus());
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(
                    Result.fail(ErrorCode.FORBIDDEN, "CSRF 校验失败，请刷新页面后重试")));
            return;
        }
        filterChain.doFilter(request, response);
    }

    /** 定长比较，避免逐字符短路带来的时序差异。 */
    private static boolean matches(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
