package com.csu.loop.mapper;

import com.csu.loop.entity.Category;
import com.csu.loop.entity.CreditLog;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.Report;
import com.csu.loop.entity.Review;
import com.csu.loop.vo.CreditModerationViews.CreditEntry;
import com.csu.loop.vo.CreditModerationViews.CompletedOrder;
import com.csu.loop.vo.CreditModerationViews.ReportView;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface CreditModerationMapper {
    List<CreditEntry> listCredit(@Param("userId") Long userId, @Param("reasonType") String reasonType);
    CreditLog lockCredit(@Param("id") Long id);
    Integer currentCredit(@Param("userId") Long userId);
    Integer lockCreditAccount(@Param("userId") Long userId);
    boolean hasAppeal(@Param("creditLogId") Long creditLogId);
    Long submittedReview(@Param("orderId") Long orderId, @Param("fromUserId") Long fromUserId);
    List<Review> listReviews(@Param("userId") Long userId);
    List<CompletedOrder> listCompletedOrders(@Param("userId") Long userId, @Param("cutoff") LocalDateTime cutoff);

    Item lockItem(@Param("itemId") Long itemId);
    boolean hasPendingReport(@Param("itemId") Long itemId, @Param("reporterId") Long reporterId,
                             @Param("reportType") String reportType);
    List<ReportView> listReports(@Param("handleStatus") Integer handleStatus, @Param("reportType") String reportType);
    Report lockReport(@Param("reportId") Long reportId);
    int decideReport(@Param("id") Long id, @Param("status") int status, @Param("operator") String operator,
                     @Param("at") LocalDateTime at, @Param("remark") String remark, @Param("target") Long target);
    int takeDown(@Param("itemId") Long itemId);
    int disableStudent(@Param("userId") Long userId);
    boolean hasPublishRestriction(@Param("userId") Long userId);
    List<Category> listCategories();
    List<Category> lockCategories();
    int saveCategory(@Param("category") Category category);
    int hideCategory(@Param("id") Long id);
}
