package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.auth.CampusAuthRequest;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.vo.AuthReviewVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
public class CampusAuthService {

    private final UserMapper users;
    private final NotifyMapper notifications;
    private final CampusCodeService codes;

    public CampusAuthService(UserMapper users, NotifyMapper notifications, CampusCodeService codes) {
        this.users = users;
        this.notifications = notifications;
        this.codes = codes;
    }

    public long codeResendAfter(SessionUser student) {
        PermissionUtil.checkRole(student, Const.ROLE_STUDENT);
        return codes.remainingSeconds(student.getUserId());
    }

    public int sendCode(AuthenticatedAccount account, CampusAuthRequest.SendCode request) {
        Long studentId = checkApplicant(account, request.studentNo());
        codes.issue(studentId, request.studentNo(), request.campusEmail().toLowerCase(Locale.ROOT));
        return CampusCodeService.EXPIRES_IN_SECONDS;
    }

    public ApplicationStatus submit(AuthenticatedAccount account, CampusAuthRequest.Verify request) {
        Long studentId = checkApplicant(account, request.studentNo());
        String email = request.campusEmail().toLowerCase(Locale.ROOT);
        codes.consume(studentId, request.studentNo(), email, request.code());

        try {
            if (users.submitCampusAuth(studentId, request.studentNo(), email) != 1) {
                throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "校园身份核对申请已提交或状态已变更");
            }
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.PARAM_ERROR, "该学号已被其他账号使用");
        }
        return new ApplicationStatus(0, true);
    }

    public PageResult<AuthReviewVO> listPending(SessionUser admin, PageQuery query) {
        PermissionUtil.checkRole(admin, Const.ROLE_ADMIN);
        Page<User> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(users::listPendingCampusAuth);
        List<AuthReviewVO> entries = page.stream().map(user -> new AuthReviewVO(user.getId(), user.getUsername(),
                user.getRealName(), user.getStudentNo(), user.getCampusEmail(), user.getCampus(), user.getAuthStatus(),
                Integer.valueOf(1).equals(user.getAuthPending()), user.getUpdateTime()))
                .toList();
        return new PageResult<>(entries, page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public ReviewResult review(SessionUser admin, CampusAuthRequest.Review request, LocalDateTime expectedSubmittedAt) {
        PermissionUtil.checkRole(admin, Const.ROLE_ADMIN);
        String remark = request.remark() == null ? "" : request.remark().strip();
        if (!request.pass() && remark.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "请填写驳回原因");
        }
        if (users.reviewCampusAuth(request.userId(), request.pass(), expectedSubmittedAt) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "此申请已处理或账号状态已变更");
        }

        String outcome = request.pass() ? "已通过" : "未通过";
        Notify notify = new Notify();
        notify.setUserId(request.userId());
        notify.setSenderId(admin.getUserId());
        notify.setTitle("校园身份核对" + outcome);
        notify.setContent(remark.isEmpty() ? "您的校园身份核对" + outcome + "。" : "审核意见：" + remark);
        notify.setNotifyType("audit");
        notify.setIsRead(0);
        notify.setRefId(request.userId());
        if (notifications.insert(notify) != 1) {
            throw new BizException(ErrorCode.SYSTEM_ERROR);
        }
        return new ReviewResult(request.userId(), request.pass() ? 1 : 2);
    }

    private Long checkApplicant(AuthenticatedAccount account, String studentNo) {
        SessionUser student = account.principal();
        PermissionUtil.checkRole(student, Const.ROLE_STUDENT);
        if (account.authPending() || Integer.valueOf(1).equals(student.getAuthStatus())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "无需重复提交校园身份核对");
        }
        if (users.otherUserHasStudentNo(student.getUserId(), studentNo)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "该学号已被其他账号使用");
        }
        return student.getUserId();
    }

    public record ApplicationStatus(int authStatus, boolean authPending) {}

    public record ReviewResult(Long userId, int authStatus) {}
}
