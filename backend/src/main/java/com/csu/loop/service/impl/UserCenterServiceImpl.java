package com.csu.loop.service.impl;

import com.csu.loop.dto.PasswordDTO;
import com.csu.loop.dto.ProfileUpdateDTO;
import com.csu.loop.entity.CreditLog;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.UserCenterService;
import com.csu.loop.util.MaskUtil;
import com.csu.loop.util.PasswordUtil;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.vo.CreditEntryVO;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.UserCreditVO;
import com.csu.loop.vo.UserProfileVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 「个人中心与信用档案」模块实现（B43 / B44 / B45 / X06）。
 *
 * <p>安全边界：
 * <ul>
 *   <li>所有读写都以控制层传入的 SessionUser 主键为准，绝不从入参读取 userId；</li>
 *   <li>资料输出只走 {@link UserProfileVO} 白名单，学号经 {@link MaskUtil#maskStudentNo(String)} 中间脱敏；</li>
 *   <li>资料更新 SQL 固定只 SET real_name / college / campus / contact 四列；</li>
 *   <li>改密码必须核对原密码，失败按同一会话 5 次 / 60 秒防爆破，Redis 不可用时经
 *       {@link SafeRedisHelper} 降级放行。</li>
 * </ul>
 */
@Service
public class UserCenterServiceImpl implements UserCenterService {

    private static final String PWD_FAIL_KEY_PREFIX = "pwd:fail:";
    private static final int PWD_FAIL_LIMIT = 5;
    private static final long PWD_FAIL_TTL_SECONDS = 60L;
    private static final int RECENT_CREDIT_LIMIT = 5;

    private final UserMapper userMapper;
    private final SafeRedisHelper safeRedisHelper;

    public UserCenterServiceImpl(UserMapper userMapper, SafeRedisHelper safeRedisHelper) {
        this.userMapper = userMapper;
        this.safeRedisHelper = safeRedisHelper;
    }

    @Override
    public UserProfileVO profile(SessionUser me) {
        User user = requireUser(me.getUserId());
        long onSaleCount = userMapper.countOnSaleItems(user.getId());
        long ongoingOrderCount = userMapper.countOngoingOrders(user.getId());
        return toProfileVO(user, onSaleCount, ongoingOrderCount);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserProfileVO updateProfile(ProfileUpdateDTO dto, SessionUser me) {
        // 额外字段已在 Jackson 层丢弃；这里只把四个白名单字段拼进固定 SET，userId 只取会话主体。
        userMapper.updateProfile(me.getUserId(), dto.realName().strip(), dto.college().strip(),
                dto.campus().strip(), dto.contact().strip());
        return profile(me);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(PasswordDTO dto, HttpServletRequest request, SessionUser me) {
        if (!Objects.equals(dto.newPassword(), dto.confirmPassword())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "两次输入的新密码不一致");
        }

        HttpSession session = request.getSession(false);
        String failKey = PWD_FAIL_KEY_PREFIX + (session == null ? "u:" + me.getUserId() : session.getId());
        SafeRedisHelper.RedisRead<String> failRead = safeRedisHelper.getWithStatus(failKey);
        int failCount = 0;
        if (!failRead.isUnavailable()) {
            failCount = parseCount(failRead.getValue());
            if (failCount >= PWD_FAIL_LIMIT) {
                throw new BizException(ErrorCode.OLD_PASSWORD_ERROR, "原密码连续错误次数过多，请 60 秒后再试");
            }
        }

        String currentHash = userMapper.selectPasswordById(me.getUserId());
        if (currentHash == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (!PasswordUtil.matches(dto.oldPassword(), currentHash)) {
            // 仅累计次数；任何密码明文/散列都不进入日志或异常信息。
            safeRedisHelper.setEx(failKey,
                    String.valueOf(Math.min(failCount + 1, PWD_FAIL_LIMIT)), PWD_FAIL_TTL_SECONDS);
            throw new BizException(ErrorCode.OLD_PASSWORD_ERROR);
        }

        userMapper.updatePassword(me.getUserId(), PasswordUtil.encode(dto.newPassword()));
        // 仅靠 changeSessionId 轮换会话标识：当前合法登录（含 SessionUser）保留，旧密码在库中已失效。
        request.changeSessionId();
        safeRedisHelper.delete(failKey);
    }

    @Override
    public UserCreditVO creditArchive(SessionUser me) {
        User user = requireUser(me.getUserId());
        List<CreditEntryVO> recent = userMapper.selectRecentCreditLogs(me.getUserId(), RECENT_CREDIT_LIMIT)
                .stream()
                .map(UserCenterServiceImpl::toCreditEntryVO)
                .toList();
        int score = user.getCreditScore() == null ? 0 : user.getCreditScore();
        return new UserCreditVO(user.getCreditScore(), creditLevel(score), levelScale(), recent);
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectProfileById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return user;
    }

    private static UserProfileVO toProfileVO(User user, long onSaleCount, long ongoingOrderCount) {
        int score = user.getCreditScore() == null ? 0 : user.getCreditScore();
        return new UserProfileVO(
                user.getUsername(),
                user.getRealName(),
                MaskUtil.maskStudentNo(user.getStudentNo()),
                user.getCollege(),
                user.getCampus(),
                user.getContact(),
                user.getRole(),
                user.getAuthStatus(),
                user.getCreditScore(),
                creditLevel(score),
                onSaleCount,
                ongoingOrderCount
        );
    }

    private static CreditEntryVO toCreditEntryVO(CreditLog log) {
        return new CreditEntryVO(log.getId(), log.getChangeValue(), log.getReasonType(),
                log.getRefId(), log.getRemark(), log.getCreateTime());
    }

    private static int parseCount(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** 四档等级：受限 &lt;60、一般 60、良好 70、优秀 90+（对齐概要设计 14 页刻度）。 */
    private static String creditLevel(int score) {
        if (score < 60) {
            return "受限";
        }
        if (score < 70) {
            return "一般";
        }
        if (score < 90) {
            return "良好";
        }
        return "优秀";
    }

    private static List<UserCreditVO.Level> levelScale() {
        return List.of(
                new UserCreditVO.Level("restricted", "受限", 0, 59),
                new UserCreditVO.Level("normal", "一般", 60, 69),
                new UserCreditVO.Level("good", "良好", 70, 89),
                new UserCreditVO.Level("excellent", "优秀", 90, null)
        );
    }
}
