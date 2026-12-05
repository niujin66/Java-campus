package com.csu.loop.vo;

import com.csu.loop.entity.Category;
import com.csu.loop.entity.Review;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

public final class CreditModerationViews {
    private CreditModerationViews() {}

    public record CreditEntry(Long creditLogId, Integer changeValue, String reasonType, Long refId,
                              String remark, LocalDateTime createTime, Integer appealStatus) {}

    public record ReviewView(Long reviewId, Integer score, String content, List<String> tags,
                             LocalDateTime createTime, String reviewerName) {
        public static ReviewView from(Review review) {
            String tags = review.getTags();
            return new ReviewView(review.getId(), review.getScore(), review.getContent(),
                    tags == null || tags.isBlank() ? List.of() : Arrays.asList(tags.split(",")),
                    review.getCreateTime(), "匿名同学");
        }
    }

    public record ReviewCreated(Long reviewId) {}

    public record CompletedOrder(Long orderId, String orderNo, LocalDateTime finishTime,
                                 Long reviewId, boolean canReview) {}

    public record ReviewEligibility(Long orderId, String orderNo, Integer orderStatus, Long otherUserId,
                                    LocalDateTime deadline, Long reviewId, boolean canReview) {}

    public record ReportView(Long reportId, Long reporterId, Long itemId, String reportType, String reportContent,
                             Integer handleStatus, LocalDateTime handleTime, String handleRemark,
                             Long refId, String decision, LocalDateTime createTime, String itemTitle, Long itemOwnerId,
                             Integer originalDelta, String originalReason, Long originalBusinessRef) {}

    public record ReportState(Long reportId, Integer handleStatus) {}

    public record CategoryView(Long id, String name, Long parentId, Integer sortNo, Integer isShow) {
        public static CategoryView from(Category category) {
            return new CategoryView(category.getId(), category.getCategoryName(), category.getParentId(),
                    category.getSortNo(), category.getIsShow());
        }
    }

    public record CategoryList(List<CategoryView> categories) {}

    public record CategoryUpdated(Long id, int isShow) {}

    public record PublicationPolicy(int creditScore, boolean canPublish, boolean observation,
                                    boolean restrictedByAdmin, List<CategoryView> categories) {}
}
