package com.csu.loop.service;

import com.csu.loop.dto.PasswordDTO;
import com.csu.loop.dto.ProfileUpdateDTO;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.UserCreditVO;
import com.csu.loop.vo.UserProfileVO;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 「个人中心与信用档案」模块服务（B43 / B44 / B45 / X06）。
 *
 * <p>所有方法只接收控制器从 Session 取出的 {@link SessionUser}，不接收任何请求体/查询串/路径参数里的 userId。
 */
public interface UserCenterService {

    /** B43：本人最新档案 + 横向三项统计（信用分 / 在售发布 / 进行中流转）。 */
    UserProfileVO profile(SessionUser me);

    /** B45：白名单四字段更新后回查本人档案。 */
    UserProfileVO updateProfile(ProfileUpdateDTO dto, SessionUser me);

    /** B44：校验两次新密码 → 核对原密码 → 写入新散列 → 轮换会话标识。 */
    void changePassword(PasswordDTO dto, HttpServletRequest request, SessionUser me);

    /** X06：本人信用总分、等级刻度与近几笔流水摘要。 */
    UserCreditVO creditArchive(SessionUser me);
}
