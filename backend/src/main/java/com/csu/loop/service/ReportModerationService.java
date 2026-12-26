package com.csu.loop.service;

import com.csu.loop.dto.CreditModerationRequests.Decision;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.entity.CreditLog;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.Report;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CreditModerationMapper;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.ReportMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.vo.CreditModerationViews.ReportState;
import com.csu.loop.vo.CreditModerationViews.ReportView;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

import static com.csu.loop.service.CreditArchiveService.APPEAL;
import static com.csu.loop.service.CreditArchiveService.SHANGHAI;

@Service
public class ReportModerationService {
    private static final Set<String> ITEM_TYPES = Set.of("MISLEADING", "PROHIBITED", "NO_SHOW", "HARASSMENT", "OTHER");
    private static final Set<String> ITEM_DECISIONS = Set.of("takedown", "deduct", "restrict_publish", "ban", "reject");

    private final CreditModerationMapper data;
    private final ReportMapper reports;
    private final NotifyMapper notifications;
    private final CreditService credit;

    public ReportModerationService(CreditModerationMapper data, ReportMapper reports, NotifyMapper notifications,
                                   CreditService credit) {
        this.data = data;
        this.reports = reports;
        this.notifications = notifications;
        this.credit = credit;
    }

    @Transactional(rollbackFor = Exception.class)
    public ReportState create(SessionUser student, com.csu.loop.dto.CreditModerationRequests.Report input) {
        PermissionUtil.checkRole(student, Const.ROLE_STUDENT);
        if (!Integer.valueOf(1).equals(student.getAuthStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "请先完成校园身份核对");
        }
        String type = input.reportType().strip().toUpperCase(Locale.ROOT);
        if (!ITEM_TYPES.contains(type)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "请选择物品举报类型");
        }
        Item item = data.lockItem(input.itemId());
        Long reporter = student.getUserId();
        if (item == null || !Integer.valueOf(0).equals(item.getIsDeleted())
                || !(Integer.valueOf(1).equals(item.getStatus()) || Integer.valueOf(2).equals(item.getStatus()))
                || reporter.equals(item.getOwnerId())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该物品当前无法举报");
        }
        if (data.hasPendingReport(item.getId(), reporter, type)) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "同类举报已在待处理队列");
        }
        Report report = new Report();
        report.setReporterId(reporter);
        report.setItemId(item.getId());
        report.setReportType(type);
        report.setReportContent(input.content().strip());
        report.setHandleStatus(0);
        reports.insert(report);
        return new ReportState(report.getId(), 0);
    }

    public PageResult<ReportView> list(SessionUser admin, PageQuery query, Integer status, String type) {
        PermissionUtil.checkRole(admin, Const.ROLE_ADMIN);
        try (Page<ReportView> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> data.listReports(status, type))) {
            return new PageResult<>(page.stream().map(this::view).toList(),
                    page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ReportState decide(SessionUser admin, Decision input) {
        PermissionUtil.checkRole(admin, Const.ROLE_ADMIN);
        Report report = data.lockReport(input.reportId());
        if (report == null || !Integer.valueOf(0).equals(report.getHandleStatus())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "工单已处理或不存在");
        }
        boolean appeal = APPEAL.equalsIgnoreCase(report.getReportType());
        String decision = input.decision().strip().toLowerCase(Locale.ROOT);
        if (!(appeal ? Set.of("refund", "reject").contains(decision) : ITEM_DECISIONS.contains(decision))) {
            throw new BizException(ErrorCode.PARAM_ERROR, "处置方式与工单类型不匹配");
        }
        Long affected = null;
        int status = "reject".equals(decision) ? 2 : 1;
        if (appeal && status == 1) {
            refund(report);
        } else if (!appeal && report.getItemId() != null) {
            Item item = data.lockItem(report.getItemId());
            if (item != null) {
                affected = item.getOwnerId();
            }
            if (status == 1) {
                if (affected == null) {
                    throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "找不到举报关联的物主");
                }
                applyItemDecision(report, affected, decision);
            }
        } else if (status == 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "工单缺少关联物品");
        }
        String remark = input.remark() == null ? "" : input.remark().strip();
        Long publishTarget = "restrict_publish".equals(decision) ? affected : null;
        if (data.decideReport(report.getId(), status, admin.getUsername(), LocalDateTime.now(SHANGHAI),
                "[" + decision + "] " + remark, publishTarget) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "工单已处理");
        }
        String label = switch (decision) {
            case "takedown" -> "已下架物品";
            case "deduct" -> "违规扣除 15 分";
            case "restrict_publish" -> "已限制发布";
            case "ban" -> "已封禁账号";
            case "refund" -> "申诉通过，已退回原扣分";
            default -> appeal ? "申诉已驳回" : "举报已驳回";
        };
        notify(admin, report, report.getReporterId(), appeal ? "积分申诉结果" : "举报处理结果", label, remark);
        if (affected != null && !affected.equals(report.getReporterId())) {
            notify(admin, report, affected, status == 1 ? "违规处置通知" : "举报处理结果", label, remark);
        }
        return new ReportState(report.getId(), status);
    }

    private void refund(Report report) {
        CreditLog original = report.getRefId() == null ? null : data.lockCredit(report.getRefId());
        if (original == null || !report.getReporterId().equals(original.getUserId()) || original.getChangeValue() >= 0) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "申诉缺少有效的原扣分流水");
        }
        credit.refundAppeal(original);
    }

    private void applyItemDecision(Report report, Long owner, String decision) {
        switch (decision) {
            case "takedown" -> {
                if (data.takeDown(report.getItemId()) != 1) {
                    throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物品状态已变化。有流转占用时请先由关联业务解除占用");
                }
            }
            case "deduct" -> credit.change(owner, "report_valid", report.getId(), "report:" + report.getId());
            case "ban" -> {
                if (data.disableStudent(owner) != 1) {
                    throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物主已停用或无法封禁");
                }
            }
            case "restrict_publish" -> {
                if (data.lockCreditAccount(owner) == null) {
                    throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物主已停用或无法限制发布");
                }
            }
            default -> throw new BizException(ErrorCode.PARAM_ERROR, "未知处置方式");
        }
    }

    private void notify(SessionUser admin, Report report, Long recipient, String title, String label, String remark) {
        Notify notice = new Notify();
        notice.setUserId(recipient);
        notice.setSenderId(admin.getUserId());
        notice.setRefId(report.getId());
        notice.setNotifyType("audit");
        notice.setIsRead(0);
        notice.setTitle(title);
        notice.setContent(remark.isBlank() ? label : label + "。处理说明：" + remark);
        notifications.insert(notice);
    }

    private ReportView view(ReportView report) {
        String remark = report.handleRemark();
        String decision = null;
        if (remark != null && remark.startsWith("[")) {
            int end = remark.indexOf("] ");
            if (end > 0) {
                String code = remark.substring(1, end);
                if (ITEM_DECISIONS.contains(code) || "refund".equals(code)) {
                    decision = code;
                    remark = remark.substring(end + 2);
                }
            }
        }
        return new ReportView(report.reportId(), report.reporterId(), report.itemId(), report.reportType(),
                report.reportContent(), report.handleStatus(), report.handleTime(), remark,
                report.refId(), decision, report.createTime(), report.itemTitle(), report.itemOwnerId(),
                report.originalDelta(), report.originalReason(), report.originalBusinessRef());
    }
}
