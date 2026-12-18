package com.csu.loop.controller;

import com.csu.loop.dto.PasswordDTO;
import com.csu.loop.dto.ProfileUpdateDTO;
import com.csu.loop.service.UserCenterService;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.UserCreditVO;
import com.csu.loop.vo.UserProfileVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 「个人中心与信用档案」模块接口（B43 / B44 / B45 / X06）。
 *
 * <p>本类只做参数绑定与 {@link Result} 包装，不注入 Mapper。
 * <b>所有 userId 一律取自 Session 中的 {@link SessionUser}</b>，绝不从请求体、查询参数或路径参数读取。
 * 出参一律为专用 VO（{@link UserProfileVO} / {@link UserCreditVO}），不回传 password。
 */
@RestController
@RequestMapping("/api/user")
public class UserCenterController {

    private final UserCenterService userCenterService;

    public UserCenterController(UserCenterService userCenterService) {
        this.userCenterService = userCenterService;
    }

    /** B43 GET /api/user/profile：本人最新档案与三项统计。 */
    @GetMapping("/profile")
    public Result<UserProfileVO> profile(HttpSession session) {
        SessionUser me = PermissionUtil.requireLogin(session);
        return Result.ok(userCenterService.profile(me));
    }

    /** B45 POST /api/user/profile/update：仅白名单四字段。 */
    @PostMapping("/profile/update")
    public Result<UserProfileVO> updateProfile(@Valid @RequestBody ProfileUpdateDTO body, HttpSession session) {
        SessionUser me = PermissionUtil.requireLogin(session);
        return Result.ok(userCenterService.updateProfile(body, me));
    }

    /** B44 POST /api/user/password：核对原密码并在成功后轮换 Session 标识。 */
    @PostMapping("/password")
    public Result<Void> changePassword(@Valid @RequestBody PasswordDTO body, HttpServletRequest request) {
        SessionUser me = PermissionUtil.requireLogin(request.getSession(false));
        userCenterService.changePassword(body, request, me);
        return Result.ok(null);
    }

    /** X06 GET /api/user/credit：本人信用总分、等级刻度及近几笔流水摘要。 */
    @GetMapping("/credit")
    public Result<UserCreditVO> creditArchive(HttpSession session) {
        SessionUser me = PermissionUtil.requireLogin(session);
        return Result.ok(userCenterService.creditArchive(me));
    }
}
