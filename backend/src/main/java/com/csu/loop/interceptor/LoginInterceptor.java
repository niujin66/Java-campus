package com.csu.loop.interceptor;

import com.csu.loop.exception.ErrorCode;
import com.csu.loop.util.Const;
import com.csu.loop.util.Result;
import com.csu.loop.vo.SessionUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * /api 登录与账号状态拦截器（放行清单在 WebMvcConfig 中集中配置）
 */
@Component
public class LoginInterceptor implements HandlerInterceptor {

    private final ObjectMapper objectMapper;

    public LoginInterceptor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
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
        if (user.getStatus() != null && user.getStatus() == 0) {
            session.invalidate();
            writeError(response, ErrorCode.ACCOUNT_DISABLED);
            return false;
        }
        return true;
    }

    private void writeError(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.getHttpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(code)));
    }
}
