package com.csu.loop.controller;

import com.csu.loop.dto.auth.LoginRequest;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.util.Const;
import com.csu.loop.util.Result;
import com.csu.loop.vo.AuthSessionVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class LoginController {

    private final LoginService loginService;

    public LoginController(LoginService loginService) {
        this.loginService = loginService;
    }

    @PostMapping("/login")
    public Result<AuthSessionVO> login(@Valid @RequestBody LoginRequest body,
                                      HttpServletRequest request, HttpServletResponse response) {
        AuthenticatedAccount account = loginService.authenticate(body);
        HttpSession previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        HttpSession session = request.getSession(true);
        session.setAttribute(Const.SESSION_USER, account.principal());
        if (body.remember()) {
            session.setMaxInactiveInterval((int) Duration.ofHours(8).toSeconds());
        }
        return sessionView(account, session, response);
    }

    @GetMapping("/auth/session")
    public Result<AuthSessionVO> currentSession(
            @RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
            HttpServletRequest request, HttpServletResponse response) {
        return sessionView(account, request.getSession(false), response);
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        request.getSession(false).invalidate();
        return Result.ok(null);
    }

    private static Result<AuthSessionVO> sessionView(AuthenticatedAccount account, HttpSession session,
                                                     HttpServletResponse response) {
        String token = (String) session.getAttribute(Const.SESSION_CSRF);
        if (token == null) {
            token = UUID.randomUUID().toString();
            session.setAttribute(Const.SESSION_CSRF, token);
        }
        response.setHeader(Const.CSRF_HEADER, token);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(account.view(token));
    }
}
