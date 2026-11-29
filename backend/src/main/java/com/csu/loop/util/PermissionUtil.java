package com.csu.loop.util;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.vo.SessionUser;
import jakarta.servlet.http.HttpSession;

import java.util.Arrays;

/**
 * 服务端权限与资源归属校验工具
 */
public final class PermissionUtil {

    private PermissionUtil() {
    }

    public static SessionUser requireLogin(HttpSession session) {
        if (session == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        SessionUser u = (SessionUser) session.getAttribute(Const.SESSION_USER);
        if (u == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (u.getStatus() != null && u.getStatus() == 0) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        return u;
    }

    public static SessionUser requireVerifiedStudent(HttpSession session) {
        SessionUser u = requireLogin(session);
        if (!Const.ROLE_STUDENT.equals(u.getRole()) || u.getAuthStatus() == null || u.getAuthStatus() != 1) {
            throw new BizException(ErrorCode.FORBIDDEN, "请先完成校园身份核对通过后再操作");
        }
        return u;
    }

    public static void checkRole(SessionUser u, String... allowed) {
        if (u == null || Arrays.stream(allowed).noneMatch(r -> r.equals(u.getRole()))) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
