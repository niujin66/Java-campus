package com.csu.loop.service;

import com.csu.loop.dto.CreditModerationRequests.Appeal;
import com.csu.loop.dto.CreditModerationRequests.Review;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.entity.CreditLog;
import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.entity.Report;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CreditModerationMapper;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ReportMapper;
import com.csu.loop.mapper.ReviewMapper;
import com.csu.loop.vo.CreditModerationViews.CompletedOrder;
import com.csu.loop.vo.CreditModerationViews.CreditEntry;
import com.csu.loop.vo.CreditModerationViews.ReportState;
import com.csu.loop.vo.CreditModerationViews.ReviewCreated;
import com.csu.loop.vo.CreditModerationViews.ReviewEligibility;
import com.csu.loop.vo.CreditModerationViews.ReviewView;
import com.csu.loop.vo.PageResult;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
public class CreditArchiveService {
    static final String APPEAL = "APPEAL";
    static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final CreditModerationMapper data;
    private final ReportMapper reports;
    private final ExchangeOrderMapper orders;
    private final ReviewMapper reviews;
    private final CreditService credit;
    private final Clock clock;

    @Autowired
    public CreditArchiveService(CreditModerationMapper data, ReportMapper reports, ExchangeOrderMapper orders,
                                ReviewMapper reviews, CreditService credit) {
        this(data, reports, orders, reviews, credit, Clock.system(SHANGHAI));
    }

    CreditArchiveService(CreditModerationMapper data, ReportMapper reports, ExchangeOrderMapper orders,
                         ReviewMapper reviews, CreditService credit, Clock clock) {
        this.data = data;
        this.reports = reports;
        this.orders = orders;
        this.reviews = reviews;
        this.credit = credit;
        this.clock = clock;
    }

    public PageResult<CreditEntry> list(Long userId, PageQuery query, String reasonType) {
        try (Page<CreditEntry> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> data.listCredit(userId, reasonType))) {
            return new PageResult<>(List.copyOf(page), page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ReportState appeal(Long userId, Appeal input) {
        CreditLog original = data.lockCredit(input.creditLogId());
        if (original == null || !userId.equals(original.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能申诉自己的积分流水");
        }
        if (original.getChangeValue() >= 0 || data.hasAppeal(original.getId())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "这条积分流水无法再次申诉");
        }
        Report record = new Report();
        record.setReporterId(userId);
        record.setReportType(APPEAL);
        record.setReportContent(input.reason().strip());
        record.setRefId(original.getId());
        record.setHandleStatus(0);
        reports.insert(record);
        return new ReportState(record.getId(), 0);
    }

    public ReviewEligibility eligibility(Long userId, Long orderId) {
        ExchangeOrder order = participantOrder(userId, orderId);
        LocalDateTime deadline = deadline(order);
        Long submitted = data.submittedReview(orderId, userId);
        boolean canReview = submitted == null && isComplete(order, deadline)
                && !LocalDateTime.now(clock).isAfter(deadline);
        return new ReviewEligibility(orderId, order.getOrderNo(), order.getOrderStatus(),
                otherParticipant(userId, order), deadline, submitted, canReview);
    }

    public PageResult<CompletedOrder> completedOrders(Long userId, PageQuery query) {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusDays(7);
        try (Page<CompletedOrder> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> data.listCompletedOrders(userId, cutoff))) {
            return new PageResult<>(List.copyOf(page), page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ReviewCreated review(Long userId, Review input) {
        ExchangeOrder order = participantOrder(userId, input.orderId());
        LocalDateTime deadline = deadline(order);
        if (!isComplete(order, deadline)) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "完成流转后才能评价");
        }
        if (LocalDateTime.now(clock).isAfter(deadline)) {
            throw new BizException(ErrorCode.REVIEW_EXPIRED);
        }
        List<String> tags = input.tags() == null ? List.of() : input.tags().stream().map(String::strip).distinct().toList();
        if (tags.stream().anyMatch(tag -> tag.isBlank() || tag.contains(","))) {
            throw new BizException(ErrorCode.PARAM_ERROR, "评价标签不能为空或包含逗号");
        }
        Long other = otherParticipant(userId, order);
        var review = new com.csu.loop.entity.Review();
        review.setOrderId(input.orderId());
        review.setFromUserId(userId);
        review.setToUserId(other);
        review.setScore(input.score());
        review.setContent(input.content() == null ? null : input.content().strip());
        review.setTags(String.join(",", tags));
        try {
            reviews.insert(review);
        } catch (DuplicateKeyException failure) {
            throw new BizException(ErrorCode.DUPLICATE_REVIEW);
        }
        if (input.score() >= 4) {
            credit.change(other, "good_review", order.getId(), "review:" + order.getId() + ":" + userId);
        }
        return new ReviewCreated(review.getId());
    }

    public PageResult<ReviewView> reviews(Long userId, PageQuery query) {
        try (Page<com.csu.loop.entity.Review> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> data.listReviews(userId))) {
            return new PageResult<>(page.stream().map(ReviewView::from).toList(),
                    page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
        }
    }

    private ExchangeOrder participantOrder(Long userId, Long orderId) {
        ExchangeOrder order = orders.selectById(orderId);
        if (order == null || (!userId.equals(order.getFromUserId()) && !userId.equals(order.getToUserId()))) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅流转双方可查看并提交评价");
        }
        return order;
    }

    private static Long otherParticipant(Long userId, ExchangeOrder order) {
        return userId.equals(order.getFromUserId()) ? order.getToUserId() : order.getFromUserId();
    }

    private static LocalDateTime deadline(ExchangeOrder order) {
        return order.getFinishTime() == null ? null : order.getFinishTime().plusDays(7);
    }

    private static boolean isComplete(ExchangeOrder order, LocalDateTime deadline) {
        return Integer.valueOf(3).equals(order.getOrderStatus()) && deadline != null;
    }
}
