package com.csu.loop.mapper;

import com.csu.loop.dto.ItemSearchQuery;
import com.csu.loop.entity.Item;
import com.csu.loop.vo.ItemDetailVO;
import com.csu.loop.vo.ItemSummaryVO;
import com.csu.loop.vo.MyItemVO;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 数据表 item Mapper（含流转单条件锁与按持锁归属安全解锁）
 */
public interface ItemMapper {

    Item selectById(@Param("id") Long id);

    int insert(Item record);

    int updateById(Item record);

    /**
     * 物品动态检索（B27 GET /api/item/search）。
     *
     * <p>{@code orderBySql} 是全工程唯一允许以 {@code ${}} 注入 XML 的参数，
     * 调用方必须传入 {@link ItemSearchQuery#resolvedOrderBySql()} 的结果，
     * 即经 {@link com.csu.loop.util.SortWhitelist} 白名单校验后的固定片段。
     *
     * @param q              筛选条件，可为空值字段
     * @param keywordPattern 已 trim 并转义 %/_/反斜杠的 LIKE 模式
     * @param categoryIds    已展开的有效分类 id；为 null 表示未传分类
     * @param orderBySql     白名单排序片段（已自带 i.id 二级排序键）
     */
    List<ItemSummaryVO> searchDynamic(@Param("q") ItemSearchQuery q,
                                      @Param("keywordPattern") String keywordPattern,
                                      @Param("categoryIds") Collection<Long> categoryIds,
                                      @Param("offset") long offset,
                                      @Param("limit") int limit,
                                      @Param("orderBySql") String orderBySql);

    /** B27 与列表同条件的总数（不 JOIN user，避免无意义开销）。 */
    long countSearchDynamic(@Param("q") ItemSearchQuery q,
                            @Param("keywordPattern") String keywordPattern,
                            @Param("categoryIds") Collection<Long> categoryIds);

    /** B27 空态同分类补位：只按分类、在售、未删除、非过期求购取，最多 limit 件。 */
    List<ItemSummaryVO> selectRecommendations(@Param("categoryIds") Collection<Long> categoryIds,
                                              @Param("limit") int limit,
                                              @Param("orderBySql") String orderBySql);

    /** X03 回源查询：按校区在售热门分页。 */
    List<ItemSummaryVO> selectHotPage(@Param("campus") String campus,
                                      @Param("offset") long offset,
                                      @Param("limit") int limit,
                                      @Param("orderBySql") String orderBySql);

    /** X03 热门总数，与回源查询同条件。 */
    long countHot(@Param("campus") String campus);

    /** X03 缓存命中后按 id 回库复核在售、未删除与校区；页面窗口已由 Redis 页码决定。 */
    List<ItemSummaryVO> selectOnSaleByIds(@Param("ids") Collection<Long> ids,
                                          @Param("campus") String campus,
                                          @Param("orderBySql") String orderBySql);

    /* ================= 模块（二）闲置物品发布与管理增量方法 ================= */

    /**
     * 按「物主 + 批次标识」取整批物品（含已逻辑删除行，用于 B03 幂等判定）。
     *
     * <p>必须带 {@code ownerId}：{@code batch_key} 会经 B06/B07 出参泄露给任何调用方，
     * 若只按 batchKey 命中就返回既有 itemIds，别人复读你的 batchKey 就能拿到"发布成功"
     * 却一件都没落库的假回执。带上物主后，跨用户复用同一 batchKey 不再算幂等命中。
     *
     * <p>不能过滤 {@code is_deleted}：唯一键 {@code uk_item_batch_pos(batch_key, batch_pos)}
     * 不含删除标记，若过滤掉已删除行再重发同批次会撞唯一键。
     */
    List<Item> selectByBatchKey(@Param("batchKey") String batchKey, @Param("ownerId") Long ownerId);

    /** 本人「待审(0) + 在售(1)」且未删除的件数，用于 B03 配额校验。 */
    int countActiveAndPendingByOwner(@Param("ownerId") Long ownerId);

    /**
     * 同类寄售近 30 天均价，用于 B03 价格上限校验。
     * 无样本时返回 {@code null}，调用方据此放行入待审。
     */
    BigDecimal selectConsignAvgPrice(@Param("categoryId") Long categoryId,
                                     @Param("since") LocalDateTime since);

    /** B06 我的闲置分页列表（物主维度，已过滤逻辑删除）。 */
    List<MyItemVO> selectMyItems(@Param("ownerId") Long ownerId,
                                 @Param("status") Integer status,
                                 @Param("batchKey") String batchKey,
                                 @Param("offset") long offset,
                                 @Param("limit") int limit);

    /** B06 我的闲置总数。 */
    long countMyItems(@Param("ownerId") Long ownerId,
                      @Param("status") Integer status,
                      @Param("batchKey") String batchKey);

    /** B07 详情单查（联表带出分类名与发布人脱敏信息）。 */
    ItemDetailVO selectDetailById(@Param("id") Long id);

    /** 同批仍在售（status=1 且未删除）的余量。 */
    int countBatchRemaining(@Param("batchKey") String batchKey);

    /**
     * B04 白名单字段更新：WHERE 同时约束物主与「未被删除且状态允许编辑」，
     * 避免「先查后写」期间物品被锁定造成的 TOCTOU 越权改写。
     */
    int updateEditableById(Item record);

    /** B05 下架：仅当仍处于读到的原状态时才生效，返回 0 表示状态已变化。 */
    int updateStatusGuarded(@Param("id") Long id,
                            @Param("ownerId") Long ownerId,
                            @Param("fromStatus") Integer fromStatus,
                            @Param("toStatus") Integer toStatus);

    /** X02 逻辑删除（绝不物理 DELETE）。 */
    int markDeletedGuarded(@Param("id") Long id,
                           @Param("ownerId") Long ownerId,
                           @Param("fromStatus") Integer fromStatus);

    /** B07 浏览计数自增（异步调用，失败不影响详情）。 */
    int incrementViewCount(@Param("id") Long id);

    /* ================= 模块（三）双模式流转条件锁与解锁 ================= */

    /**
     * 流转单条件锁物：仅当 status=1、未逻辑删除且未被其他业务占用时锁定
     */
    int lockItemByOrder(@Param("itemId") Long itemId, @Param("orderId") Long orderId);

    /**
     * 按持锁归属安全解锁：仅释放由当前流转单锁定的物品
     */
    int unlockItemByOrder(@Param("itemId") Long itemId, @Param("orderId") Long orderId);

    /**
     * 核销完成：将由当前流转单锁定的物品置为 3(已完成) 并清空锁元信息
     */
    int finishItemsByOrder(@Param("orderId") Long orderId);

    /**
     * 按持锁归属回查本单实际锁定的物品（只读，供 B13 详情装配 lockedItems）
     */
    List<Item> selectByLockRef(@Param("orderId") Long orderId);

    /* ================= 模块（五）闲置快捐通道条件锁与解锁 ================= */

    /** 捐赠申请占用在售物品：status 1 -> 2，写入 donation 锁标记 */
    int lockForDonation(@Param("itemId") Long itemId,
                        @Param("donationId") Long donationId,
                        @Param("ownerId") Long ownerId,
                        @Param("now") LocalDateTime now);

    /** 审核通过后完成物品：status 2 -> 3，清除 donation 锁标记 */
    int completeDonationItem(@Param("itemId") Long itemId,
                             @Param("donationId") Long donationId,
                             @Param("now") LocalDateTime now);

    /** 驳回后释放原占用：status 2 -> 1，清除 donation 锁标记 */
    int releaseDonationItem(@Param("itemId") Long itemId,
                            @Param("donationId") Long donationId,
                            @Param("now") LocalDateTime now);
}
