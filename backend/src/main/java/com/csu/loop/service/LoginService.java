package com.csu.loop.service;

import com.csu.loop.dto.auth.LoginRequest;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.PasswordUtil;
import com.csu.loop.vo.AuthSessionVO;
import com.csu.loop.vo.SessionUser;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

@Service
public class LoginService {

    public static final String REQUEST_ACCOUNT = "authenticatedAccount";

    private static final Set<String> ROLES = Set.of(Const.ROLE_STUDENT, Const.ROLE_CLUB, Const.ROLE_ADMIN);
    private static final String DUMMY_HASH = PasswordUtil.encode(UUID.randomUUID().toString());

    private final UserMapper users;

    public LoginService(UserMapper users) {
        this.users = users;
    }

    public AuthenticatedAccount authenticate(LoginRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BizException(ErrorCode.LOGIN_FAILED);
        }
        User user = users.selectByUsername(request.username().strip());
        String hash = user == null || user.getPassword() == null ? DUMMY_HASH : user.getPassword();
        boolean matches = PasswordUtil.matches(request.password(), hash);
        if (user == null || user.getPassword() == null || !matches || !knownRole(user)
                || (request.role() != null && !request.role().equals(user.getRole()))) {
            throw new BizException(ErrorCode.LOGIN_FAILED);
        }
        return activeAccount(user);
    }

    public AuthenticatedAccount refresh(Long userId) {
        User user = users.selectAuthStateById(userId);
        if (user == null || !knownRole(user)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return activeAccount(user);
    }

    private static boolean knownRole(User user) {
        return user.getRole() != null && ROLES.contains(user.getRole());
    }

    private static AuthenticatedAccount activeAccount(User user) {
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        SessionUser principal = new SessionUser(user.getId(), user.getUsername(), user.getRealName(),
                user.getRole(), user.getCampus(), user.getAuthStatus(), user.getStatus());
        return new AuthenticatedAccount(principal, user.getCreditScore(), Integer.valueOf(1).equals(user.getAuthPending()));
    }

    public record AuthenticatedAccount(SessionUser principal, Integer creditScore, boolean authPending) {

        public AuthSessionVO view(String csrfToken) {
            String redirect = switch (principal.getRole()) {
                case Const.ROLE_ADMIN -> "/admin/stats";
                case Const.ROLE_CLUB -> "/club/donation";
                default -> "/";
            };
            return new AuthSessionVO(principal.getUserId(), principal.getUsername(), principal.getRealName(),
                    principal.getRole(), principal.getCampus(), creditScore, principal.getAuthStatus(),
                    authPending, redirect, csrfToken);
        }
    }
}
