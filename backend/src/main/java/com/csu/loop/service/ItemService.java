package com.csu.loop.service;

import com.csu.loop.dto.ItemManifestDTO;
import com.csu.loop.dto.ItemManifestRow;
import com.csu.loop.dto.ItemPublishRequest;
import com.csu.loop.dto.ItemUpdateRequest;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.ItemImage;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CategoryMapper;
import com.csu.loop.mapper.ItemImageMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.RedisKey;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.util.SensitiveWordUtil;
import com.csu.loop.vo.ItemDetailVO;
import com.csu.loop.vo.MyItemVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/**
 * 「闲置物品发布与管理」模块业务服务（B03～B07、X02）。
 *
 * <h2>事务边界（本模块最容易写错的地方）</h2>
 * <ol>
 *   <li>{@link #publish} 本身<b>不在事务内</b>：先把压缩图片暂存到磁盘，再委托
 *       {@code self.doPublish(...)}（带 {@code @Transactional}）落库；</li>
 *   <li>事务回滚<b>不会</b>删除已写入磁盘的文件，所以清理必须放在能感知失败的<b>外层</b>
 *       try/catch 里调 {@link FileService#deleteQuietly(List)}，绝不能写在事务方法内部；</li>
 *   <li>{@code self} 由 {@code @Lazy} 自注入取得，保证 {@code doPublish} 走的是事务代理，
 *       不会因「同类内部自调用」导致 {@code @Transactional} 失效。</li>
 * </ol>
 *
 * <h2>校验顺序（B03）</h2>
 * manifest 解析 → 信用分 → 件数 → <b>幂等预检</b> → 逐行字段 → 寄售价 → 加急时段 → 配额。
 *
 * <p>相对手册 (a)~(g) 顺序有<b>一处刻意调整</b>，为避免真实缺陷：
 * <b>幂等预检必须早于配额校验</b>——否则同一批次重试时，上一轮已落库的件数会把自己顶到 2003，
 * 幂等形同虚设。该调整不改变任何单点错误码的取值，只影响同一请求同时命中「超配额」与
 * 「信用分不足」时的返回优先级（幂等命中优先于两者，这是幂等语义的必然结果）。
 *
 * <h2>红线</h2>
 * 绝不物理删除 item；绝不改写 create_time；金额一律 {@code BigDecimal.setScale(2, HALF_UP)}；
 * 时间统一 Asia/Shanghai。
 */
@Service
public class ItemService {

    private static final Logger log = LoggerFactory.getLogger(ItemService.class);

    private static final int SINGLE_ITEM = 1;
    private static final int MIN_BATCH_ITEMS = 2;
    private static final int MAX_BATCH_ITEMS = 10;
    private static final int MAX_ACTIVE_ITEMS = 10;
    private static final int TITLE_MIN_LEN = 4;
    private static final int TITLE_MAX_LEN = 40;
    private static final int MIN_ROW_IMAGES = 1;
    private static final int MAX_ROW_IMAGES = 5;
    private static final int MIN_CREDIT_SCORE = 60;
    private static final int PRICE_AVG_MULTIPLE = 3;
    private static final int PRICE_WINDOW_DAYS = 30;

    private static final int MAX_DESCRIPTION_LEN = 1000;
    private static final int MAX_TRADE_PLACE_LEN = 50;
    private static final int MAX_EXPECT_ITEM_LEN = 100;
    private static final int MAX_CAMPUS_LEN = 30;
    private static final int MAX_CONDITION_LEN = 20;
    private static final int MAX_BATCH_KEY_LEN = 36;

    private static final String TRADE_MODE_EXCHANGE = "exchange";
    private static final String TRADE_MODE_CONSIGN = "consign";
    private static final String LISTING_KIND_OFFER = "offer";
    private static final String LISTING_KIND_WANTED = "wanted";
    private static final String UPLOAD_ITEM_PREFIX = "/upload/item/";

    private final ItemMapper itemMapper;
    private final ItemImageMapper itemImageMapper;
    private final CategoryMapper categoryMapper;
    private final UserMapper userMapper;
    private final FileService fileService;
    private final SafeRedisHelper safeRedis;
    private final ObjectMapper objectMapper;
    private final ItemStateMachine stateMachine;
    private final Executor asyncExecutor;
    private final TagWeightService tagWeightService;
    /** @Lazy 自注入：让 doPublish 走事务代理，避免同类自调用使 @Transactional 失效。 */
    private final ItemService self;

    public ItemService(ItemMapper itemMapper,
                       ItemImageMapper itemImageMapper,
                       CategoryMapper categoryMapper,
                       UserMapper userMapper,
                       FileService fileService,
                       SafeRedisHelper safeRedis,
                       ObjectMapper objectMapper,
                       ItemStateMachine stateMachine,
                       @Qualifier("asyncExecutor") Executor asyncExecutor,
                       TagWeightService tagWeightService,
                       @Lazy ItemService self) {
        this.itemMapper = itemMapper;
        this.itemImageMapper = itemImageMapper;
        this.categoryMapper = categoryMapper;
        this.userMapper = userMapper;
        this.fileService = fileService;
        this.safeRedis = safeRedis;
        this.objectMapper = objectMapper;
        this.stateMachine = stateMachine;
        this.asyncExecutor = asyncExecutor;
        this.tagWeightService = tagWeightService;
        this.self = self;
    }

    /* ============================ B03 发布 ============================ */

    /**
     * B03 {@code POST /api/item/publish}：单件或 2～10 件批量发布。
     *
     * @param me           已通过 {@code PermissionUtil.requireVerifiedStudent} 的会话用户
     * @param manifestJson multipart 中 manifest 字段的 JSON 文本
     * @param files        files[] 原始上传文件，按行 imageCount 顺序切片
     * @return 本次落库（或幂等命中）的 itemIds
     */
    public List<Long> publish(SessionUser me, String manifestJson, List<MultipartFile> files) {
        ItemPublishRequest manifest = parseManifest(manifestJson);
        List<ItemManifestRow> rows = manifest.getItems();

        // 顺序与手册 (a) 一致：先信用分，再件数
        assertCreditEnough(me.getUserId());
        assertManifestSize(rows);

        // 幂等预检：必须在配额校验之前，否则重试会被自己上一轮落库的件数顶到 2003
        String batchKey = rows.size() > SINGLE_ITEM ? normalizeBatchKey(manifest.getBatchKey()) : null;
        if (batchKey != null) {
            List<Item> existing = itemMapper.selectByBatchKey(batchKey, me.getUserId());
            if (!existing.isEmpty()) {
                return existing.stream().map(Item::getId).toList();
            }
        }

        assertSharedFields(manifest);
        assertRows(rows);
        assertDeclaredImageCount(rows, files);
        assertConsignPrices(rows);
        assertUrgentWindows(rows);
        assertQuota(me.getUserId(), rows.size());

        // 事务外暂存图片：FileService 逐件返回路径，并已自行清理批次中途失败的那部分
        List<List<String>> stagedByItem = fileService.saveBatchImages(ItemManifestDTO.fromRows(rows), files);
        // 拍平后交给既有 doPublish：模块（二）的落库契约保持不变，公共组件只额外提供「逐件」视图
        List<String> paths = flatten(stagedByItem);
        try {
            return self.doPublish(me, manifest, rows, paths, batchKey);
        } catch (RuntimeException ex) {
            // 回滚不会自动删磁盘文件，清理必须在能感知失败的外层
            fileService.deleteQuietly(paths);
            throw ex;
        }
    }

    /**
     * B03 落库事务：逐件写 item(status=0) 与 item_image(sort_no 从 0 起)，行内第 1 张图作 cover_url。
     *
     * <p>刻意保持 {@code public} 且由 {@link #publish} 经代理调用，不要在本类内部直接 {@code this.doPublish(...)}。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<Long> doPublish(SessionUser me,
                                ItemPublishRequest manifest,
                                List<ItemManifestRow> rows,
                                List<String> paths,
                                String batchKey) {
        List<Long> itemIds = new ArrayList<>(rows.size());
        int cursor = 0;
        for (int index = 0; index < rows.size(); index++) {
            ItemManifestRow row = rows.get(index);
            int declared = row.getImageCount();
            List<String> rowImages = paths.subList(cursor, cursor + declared);
            cursor += declared;

            Item item = new Item();
            item.setOwnerId(me.getUserId());
            item.setTitle(row.getTitle().strip());
            item.setCategoryId(row.getCategoryId());
            item.setConditionLevel(trimToNull(row.getConditionLevel()));
            item.setTradeMode(row.getTradeMode().strip().toLowerCase(Locale.ROOT));
            item.setExpectItem(trimToNull(row.getExpectItem()));
            item.setPrice(normalizePrice(row.getPrice()));
            item.setCampus(trimToNull(manifest.getCampus()));
            item.setTradePlace(trimToNull(manifest.getTradePlace()));
            item.setDescription(trimToNull(row.getDescription()));
            item.setCoverUrl(rowImages.get(0));
            item.setStatus(ItemStateMachine.STATUS_PENDING);
            item.setViewCount(0);
            item.setIsDeleted(0);
            item.setListingKind(normalizeListingKind(row.getListingKind()));
            item.setUrgentUntil(row.getUrgentUntil());
            // 单件：batchKey / batchPos 均留 null（uk_item_batch_pos 允许多个 NULL）
            item.setBatchKey(batchKey);
            item.setBatchPos(batchKey == null ? null : index + 1);
            item.setPickupFrom(manifest.getPickupFrom());
            item.setPickupUntil(manifest.getPickupUntil());
            item.setAllowSkill(row.getAllowSkill() == null ? 0 : row.getAllowSkill());

            itemMapper.insert(item);
            Long itemId = item.getId();
            if (itemId == null) {
                throw new BizException(ErrorCode.SYSTEM_ERROR, "物品写入未返回主键");
            }

            for (int sortNo = 0; sortNo < rowImages.size(); sortNo++) {
                ItemImage image = new ItemImage();
                image.setItemId(itemId);
                image.setImgUrl(rowImages.get(sortNo));
                image.setSortNo(sortNo);
                itemImageMapper.insert(image);
            }
            itemIds.add(itemId);
        }
        return itemIds;
    }

    /* ============================ B04 编辑 ============================ */

    /**
     * B04 {@code POST /api/item/update}：白名单字段更新 + 增量追加图片。
     *
     * <p>请求体里即使夹带 ownerId / status / viewCount / createTime / batchKey / batchPos
     * 也会被 Jackson 忽略（DTO 无这些字段），不可能被写库。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long update(SessionUser me, ItemUpdateRequest request) {
        if (request == null || request.getItemId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "缺少物品编号");
        }
        Item item = itemMapper.selectById(request.getItemId());
        if (item == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "物品不存在");
        }
        if (!me.getUserId().equals(item.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能编辑自己发布的物品");
        }
        stateMachine.assertEditable(item);

        String title = normalizeTitle(request.getTitle());
        normalizeDescription(request.getDescription());
        if (request.getCategoryId() != null && categoryMapper.selectVisibleById(request.getCategoryId()) == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "分类不存在或已隐藏");
        }

        String tradeMode = request.getTradeMode() == null
                ? item.getTradeMode() : assertTradeMode(request.getTradeMode());
        BigDecimal price = request.getPrice() == null ? item.getPrice() : normalizePrice(request.getPrice());
        // 仅当请求确实触碰价格/交易方式/分类时才复核均价上限：否则同类新上架的低价品会把均价拉低，
        // 让「只想改描述」的寄售物品被 2002 永久锁死编辑
        if (TRADE_MODE_CONSIGN.equals(tradeMode)
                && (request.getPrice() != null || request.getTradeMode() != null || request.getCategoryId() != null)) {
            Long effectiveCategory = request.getCategoryId() == null ? item.getCategoryId() : request.getCategoryId();
            assertConsignPriceAllowed(effectiveCategory, price, "该物品：");
        }

        // 仅在请求确实触碰 listingKind / urgentUntil 时校验，避免「只改描述」被早已过期的加急窗口拦住
        String listingKind = request.getListingKind() == null
                ? item.getListingKind() : assertListingKind(request.getListingKind());
        if ((request.getListingKind() != null || request.getUrgentUntil() != null)
                && LISTING_KIND_WANTED.equals(listingKind)) {
            LocalDateTime urgentUntil = request.getUrgentUntil() != null
                    ? request.getUrgentUntil() : item.getUrgentUntil();
            assertUrgentUntil(urgentUntil, "该物品：");
        }

        List<String> appended = sanitizeImageUrls(request.getImageUrls());
        List<ItemImage> currentImages = itemImageMapper.selectByItemId(item.getId());
        if (!appended.isEmpty() && currentImages.size() + appended.size() > MAX_ROW_IMAGES) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED,
                    "每件物品最多 5 张图片，当前已有 " + currentImages.size() + " 张");
        }

        Item patch = new Item();
        patch.setId(item.getId());
        // ownerId 只用于 WHERE 归属约束，updateEditableById 的 SET 子句刻意不含 owner_id
        patch.setOwnerId(me.getUserId());
        if (title != null) {
            patch.setTitle(title);
        }
        if (request.getCategoryId() != null) {
            patch.setCategoryId(request.getCategoryId());
        }
        if (request.getConditionLevel() != null) {
            patch.setConditionLevel(assertMaxLen("成色", request.getConditionLevel(), MAX_CONDITION_LEN));
        }
        if (request.getTradeMode() != null) {
            patch.setTradeMode(tradeMode);
        }
        if (request.getExpectItem() != null) {
            patch.setExpectItem(assertMaxLen("期望交换物品", request.getExpectItem(), MAX_EXPECT_ITEM_LEN));
        }
        if (request.getPrice() != null) {
            patch.setPrice(price);
        }
        if (request.getCampus() != null) {
            patch.setCampus(assertMaxLen("校区", request.getCampus(), MAX_CAMPUS_LEN));
        }
        if (request.getTradePlace() != null) {
            patch.setTradePlace(assertMaxLen("面交地点", request.getTradePlace(), MAX_TRADE_PLACE_LEN));
        }
        if (request.getDescription() != null) {
            patch.setDescription(trimToNull(request.getDescription()));
        }
        if (request.getListingKind() != null) {
            patch.setListingKind(listingKind);
        }
        if (request.getUrgentUntil() != null) {
            patch.setUrgentUntil(request.getUrgentUntil());
        }
        if (request.getPickupFrom() != null) {
            patch.setPickupFrom(request.getPickupFrom());
        }
        if (request.getPickupUntil() != null) {
            patch.setPickupUntil(request.getPickupUntil());
        }
        if (request.getAllowSkill() != null) {
            patch.setAllowSkill(assertAllowSkill(request.getAllowSkill()));
        }
        if (currentImages.isEmpty() && !appended.isEmpty()) {
            patch.setCoverUrl(appended.get(0));
        }

        // 以 patch 实际非空字段为准：请求里传了空白串时 trimToNull 会把它清成 null，
        // 若此时仍按「请求字段存在」判定会生成空的 SET 子句导致 SQL 语法错误。
        if (hasEditableField(patch)) {
            int changed = itemMapper.updateEditableById(patch);
            if (changed == 0) {
                throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物品状态已变化，请刷新后重试");
            }
        }

        int sortNo = currentImages.size();
        for (String url : appended) {
            ItemImage image = new ItemImage();
            image.setItemId(item.getId());
            image.setImgUrl(url);
            image.setSortNo(sortNo++);
            itemImageMapper.insert(image);
        }
        return item.getId();
    }

    /* ========================= B05 下架 / X02 逻辑删除 ========================= */

    /** B05 {@code POST /api/item/offShelf}：status → 4，并同步清掉本人推荐缓存。 */
    @Transactional(rollbackFor = Exception.class)
    public Long offShelf(SessionUser me, Long itemId) {
        Item item = loadOwnedItem(me, itemId);
        stateMachine.assertOffShelvable(item);
        int changed = itemMapper.updateStatusGuarded(item.getId(), me.getUserId(),
                item.getStatus(), stateMachine.offShelfTarget());
        if (changed == 0) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物品状态已变化，请刷新后重试");
        }
        evictRecommendCacheAfterCommit(me.getUserId());
        return item.getId();
    }

    /** X02 {@code POST /api/item/delete}：逻辑删除（is_deleted → 1），绝不物理 DELETE。 */
    @Transactional(rollbackFor = Exception.class)
    public Long delete(SessionUser me, Long itemId) {
        Item item = loadOwnedItem(me, itemId);
        stateMachine.assertDeletable(item);
        int changed = itemMapper.markDeletedGuarded(item.getId(), me.getUserId(), item.getStatus());
        if (changed == 0) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物品状态已变化，请刷新后重试");
        }
        evictRecommendCacheAfterCommit(me.getUserId());
        return item.getId();
    }

    /* ============================ B06 我的闲置 ============================ */

    /** B06 {@code GET /api/item/my}：按 status / batchKey 分页（默认 12 条）。 */
    public PageResult<MyItemVO> myItems(SessionUser me, Integer status, String batchKey, PageQuery query) {
        PageQuery paging = query == null ? new PageQuery() : query;
        if (status != null && (status < ItemStateMachine.STATUS_PENDING || status > ItemStateMachine.STATUS_OFF_SHELF)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "status 只能是 0～4");
        }
        String key = trimToNull(batchKey);
        int page = paging.getNormalizedPage();
        int pageSize = paging.getNormalizedPageSize();

        long total = itemMapper.countMyItems(me.getUserId(), status, key);
        if (total == 0) {
            return new PageResult<>(List.of(), 0, 0, page, pageSize);
        }
        // offset 用 long 计算：page 只保证 >= 1，int 相乘会溢出成负数，MySQL 拒绝负 OFFSET 直接 500
        long offset = Math.min((long) (page - 1) * pageSize, total);
        List<MyItemVO> list = itemMapper.selectMyItems(me.getUserId(), status, key, offset, pageSize);
        if (list == null) {
            list = List.of();
        }
        fillImages(list);
        fillBatchRemaining(list);
        int pages = (int) ((total + pageSize - 1) / pageSize);
        return new PageResult<>(list, total, pages, page, pageSize);
    }

    /* ============================ B07 物品详情 ============================ */

    /**
     * B07 {@code GET /api/item/detail}：公开可读；待审(0) 与已下架(4) 仅本人或 admin 可见。
     *
     * <p>读取成功后异步自增 view_count——失败只记日志，绝不阻断详情。
     *
     * @param me 当前会话用户，未登录传 {@code null}
     */
    public ItemDetailVO detail(SessionUser me, Long itemId) {
        if (itemId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "缺少物品编号");
        }
        ItemDetailVO detail = itemMapper.selectDetailById(itemId);
        if (detail == null || Integer.valueOf(1).equals(detail.getIsDeleted())) {
            throw new BizException(ErrorCode.FORBIDDEN, "物品不存在或已被删除");
        }
        boolean mine = me != null && me.getUserId() != null && me.getUserId().equals(detail.getOwnerId());
        boolean admin = me != null && Const.ROLE_ADMIN.equals(me.getRole());
        if (!stateMachine.isPubliclyVisible(detail.getStatus()) && !mine && !admin) {
            throw new BizException(ErrorCode.FORBIDDEN, "待审核或已下架的物品仅本人与管理员可见");
        }

        detail.setMine(mine);
        detail.setImages(itemImageMapper.selectByItemId(itemId).stream()
                .map(ItemImage::getImgUrl).toList());
        if (detail.getBatchKey() != null) {
            detail.setBatchRemaining(itemMapper.countBatchRemaining(detail.getBatchKey()));
        }
        // 内部删除标记不透给前端
        detail.setIsDeleted(null);

        touchViewCountAsync(itemId);
        touchTagWeightAsync(me, detail);
        return detail;
    }

    /* ============================ 内部方法 ============================ */

    /**
     * B07 真实浏览成功后异步记录浏览者兴趣标签。
     *
     * <p>按模块（九）契约：userId 必须是当前浏览者，标签来源为物品分类名 + 标题命中
     * 校内高频词。实际 Redis 写入在 {@link TagWeightService#touch} 的异步线程内完成；
     * 这里只做线程池提交与异常兜底，绝不让标签失败影响详情主流程。
     */
    private void touchTagWeightAsync(SessionUser viewer, ItemDetailVO detail) {
        if (viewer == null || viewer.getUserId() == null || detail == null) {
            return;
        }
        try {
            List<String> tags = tagWeightService.resolveTags(detail.getCategoryName(), detail.getTitle());
            if (!tags.isEmpty()) {
                tagWeightService.touch(viewer.getUserId(), tags, 1);
            }
        } catch (Exception ex) {
            log.warn("标签权重 touch 提交失败已忽略, userId={}, itemId={}, err={}",
                    viewer.getUserId(), detail.getId(), ex.getMessage());
        }
    }

    private ItemPublishRequest parseManifest(String manifestJson) {
        if (manifestJson == null || manifestJson.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "缺少 manifest 参数");
        }
        try {
            ItemPublishRequest manifest = objectMapper.readValue(manifestJson, ItemPublishRequest.class);
            if (manifest == null) {
                throw new BizException(ErrorCode.PARAM_ERROR, "manifest 内容为空");
            }
            return manifest;
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.PARAM_ERROR, "manifest 不是合法 JSON");
        }
    }

    private static void assertManifestSize(List<ItemManifestRow> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "manifest.items 不能为空");
        }
        int size = rows.size();
        if (size != SINGLE_ITEM && (size < MIN_BATCH_ITEMS || size > MAX_BATCH_ITEMS)) {
            throw new BizException(ErrorCode.PARAM_ERROR,
                    "单件发布需 1 件，批量发布需 2～10 件，当前 " + size + " 件");
        }
    }

    private static String normalizeBatchKey(String raw) {
        String key = trimToNull(raw);
        if (key == null) {
            return null;
        }
        if (key.length() > MAX_BATCH_KEY_LEN) {
            throw new BizException(ErrorCode.PARAM_ERROR, "batchKey 长度不能超过 36");
        }
        return key;
    }

    private void assertCreditEnough(Long userId) {
        Integer credit = userMapper.selectCreditScoreById(userId);
        if (credit == null || credit < MIN_CREDIT_SCORE) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED,
                    "诚信分低于 " + MIN_CREDIT_SCORE + " 分，暂不能发布闲置");
        }
    }

    private static void assertSharedFields(ItemPublishRequest manifest) {
        assertMaxLen("校区", manifest.getCampus(), MAX_CAMPUS_LEN);
        assertMaxLen("面交地点", manifest.getTradePlace(), MAX_TRADE_PLACE_LEN);
    }

    private void assertRows(List<ItemManifestRow> rows) {
        for (int index = 0; index < rows.size(); index++) {
            ItemManifestRow row = rows.get(index);
            String at = "第 " + (index + 1) + " 件物品：";
            if (row == null) {
                throw new BizException(ErrorCode.PARAM_ERROR, at + "内容为空");
            }
            normalizeTitle(row.getTitle(), at);
            normalizeDescription(row.getDescription(), at);
            assertMaxLen(at + "成色", row.getConditionLevel(), MAX_CONDITION_LEN);
            assertMaxLen(at + "期望交换物品", row.getExpectItem(), MAX_EXPECT_ITEM_LEN);
            if (row.getCategoryId() == null) {
                throw new BizException(ErrorCode.PARAM_ERROR, at + "请选择物品分类");
            }
            if (categoryMapper.selectVisibleById(row.getCategoryId()) == null) {
                throw new BizException(ErrorCode.PARAM_ERROR, at + "分类不存在或已隐藏");
            }
            assertTradeMode(row.getTradeMode(), at);
            assertListingKind(row.getListingKind(), at);
            assertAllowSkill(row.getAllowSkill(), at);
            Integer declared = row.getImageCount();
            if (declared == null || declared < MIN_ROW_IMAGES || declared > MAX_ROW_IMAGES) {
                throw new BizException(ErrorCode.IMAGE_EXCEEDED, at + "每件物品需 1～5 张实拍图");
            }
        }
    }

    private static void assertDeclaredImageCount(List<ItemManifestRow> rows, List<MultipartFile> files) {
        int declared = 0;
        for (ItemManifestRow row : rows) {
            declared += row.getImageCount();
        }
        int actual = files == null ? 0 : files.size();
        if (declared != actual) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED,
                    "各件声明的图片总数（" + declared + "）与上传文件数（" + actual + "）不一致");
        }
    }

    private void assertConsignPrices(List<ItemManifestRow> rows) {
        for (int index = 0; index < rows.size(); index++) {
            ItemManifestRow row = rows.get(index);
            if (!TRADE_MODE_CONSIGN.equals(row.getTradeMode().strip().toLowerCase(Locale.ROOT))) {
                continue;
            }
            assertConsignPriceAllowed(row.getCategoryId(), normalizePrice(row.getPrice()),
                    "第 " + (index + 1) + " 件物品：");
        }
    }

    /**
     * 寄售价校验：必须 > 0，且不超过同类（同 category_id、trade_mode='consign'、
     * status IN (1,3)、近 30 天）寄售均价的 3 倍；该类无样本时放行入待审。
     */
    private void assertConsignPriceAllowed(Long categoryId, BigDecimal price, String at) {
        if (price == null || price.signum() <= 0) {
            throw new BizException(ErrorCode.PRICE_INVALID, at + "寄售价格必须大于 0");
        }
        if (categoryId == null) {
            return;
        }
        LocalDateTime since = LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusDays(PRICE_WINDOW_DAYS);
        BigDecimal average = itemMapper.selectConsignAvgPrice(categoryId, since);
        if (average == null || average.signum() <= 0) {
            // 同类无样本：允许入待审，不做价格上限约束
            return;
        }
        BigDecimal cap = average.multiply(BigDecimal.valueOf(PRICE_AVG_MULTIPLE)).setScale(2, RoundingMode.HALF_UP);
        if (price.compareTo(cap) > 0) {
            throw new BizException(ErrorCode.PRICE_INVALID,
                    at + "寄售价格不得超过同类近 30 天均价（" + average.setScale(2, RoundingMode.HALF_UP)
                            + " 元）的 " + PRICE_AVG_MULTIPLE + " 倍");
        }
    }

    private static void assertUrgentWindows(List<ItemManifestRow> rows) {
        for (int index = 0; index < rows.size(); index++) {
            ItemManifestRow row = rows.get(index);
            if (!LISTING_KIND_WANTED.equals(normalizeListingKind(row.getListingKind()))) {
                continue;
            }
            assertUrgentUntil(row.getUrgentUntil(), "第 " + (index + 1) + " 件物品：");
        }
    }

    private static void assertUrgentUntil(LocalDateTime urgentUntil, String at) {
        if (urgentUntil == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "加急求购必须填写加急截止时间");
        }
        if (!urgentUntil.isAfter(LocalDateTime.now(DateUtil.ZONE_SHANGHAI))) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "加急截止时间必须晚于当前时间");
        }
    }

    private void assertQuota(Long ownerId, int incoming) {
        int existing = itemMapper.countActiveAndPendingByOwner(ownerId);
        if (existing + incoming > MAX_ACTIVE_ITEMS) {
            throw new BizException(ErrorCode.QUOTA_EXCEEDED,
                    "待审及在售物品最多 " + MAX_ACTIVE_ITEMS + " 件（当前 " + existing
                            + " 件，本次 " + incoming + " 件）");
        }
    }

    private Item loadOwnedItem(SessionUser me, Long itemId) {
        if (itemId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "缺少物品编号");
        }
        Item item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "物品不存在");
        }
        if (!me.getUserId().equals(item.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能操作自己发布的物品");
        }
        return item;
    }

    private void fillImages(List<MyItemVO> list) {
        List<Long> itemIds = list.stream().map(MyItemVO::getId).toList();
        if (itemIds.isEmpty()) {
            return;
        }
        Map<Long, List<String>> grouped = itemImageMapper.selectByItemIds(itemIds).stream()
                .collect(Collectors.groupingBy(ItemImage::getItemId, LinkedHashMap::new,
                        Collectors.mapping(ItemImage::getImgUrl, Collectors.toList())));
        for (MyItemVO vo : list) {
            vo.setImages(grouped.getOrDefault(vo.getId(), List.of()));
        }
    }

    private void fillBatchRemaining(List<MyItemVO> list) {
        Map<String, Integer> cache = new HashMap<>();
        for (MyItemVO vo : list) {
            String key = vo.getBatchKey();
            if (key == null) {
                continue;
            }
            vo.setBatchRemaining(cache.computeIfAbsent(key, itemMapper::countBatchRemaining));
        }
    }

    /**
     * 浏览计数自增：投递到既有 asyncExecutor 执行，任何失败只记日志。
     *
     * <p>刻意不用 {@code @Async} 注解——同类内部自调用不会走代理，注解会静默失效；
     * 直接投递线程池既能真正异步，也不依赖代理语义。
     */
    private void touchViewCountAsync(Long itemId) {
        try {
            asyncExecutor.execute(() -> {
                try {
                    itemMapper.incrementViewCount(itemId);
                } catch (RuntimeException ex) {
                    log.warn("浏览计数自增失败已忽略, itemId={}, err={}", itemId, ex.getMessage());
                }
            });
        } catch (RuntimeException ex) {
            log.warn("浏览计数任务投递失败已忽略, itemId={}, err={}", itemId, ex.getMessage());
        }
    }

    /** 推荐缓存必须<b>事务提交后</b>再删；无事务同步时（如单测桩掉事务管理器）直接删。 */
    private void evictRecommendCacheAfterCommit(Long ownerId) {
        String key = RedisKey.recUser(ownerId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safeRedis.delete(key);
                }
            });
            return;
        }
        safeRedis.delete(key);
    }

    /* --------------------------- 字段级小工具 --------------------------- */

    private static String normalizeTitle(String raw) {
        return normalizeTitle(raw, "");
    }

    private static String normalizeTitle(String raw, String at) {
        String title = raw == null ? "" : raw.strip();
        if (title.length() < TITLE_MIN_LEN || title.length() > TITLE_MAX_LEN) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "标题需 " + TITLE_MIN_LEN + "～" + TITLE_MAX_LEN + " 字");
        }
        if (SensitiveWordUtil.contains(title)) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "标题包含违禁词");
        }
        return title;
    }

    private static void normalizeDescription(String raw) {
        normalizeDescription(raw, "");
    }

    private static void normalizeDescription(String raw, String at) {
        if (raw == null) {
            return;
        }
        if (raw.length() > MAX_DESCRIPTION_LEN) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "描述不能超过 " + MAX_DESCRIPTION_LEN + " 字");
        }
        if (SensitiveWordUtil.contains(raw)) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "描述包含违禁词");
        }
    }

    private static String assertTradeMode(String raw) {
        return assertTradeMode(raw, "");
    }

    private static String assertTradeMode(String raw, String at) {
        String mode = raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
        if (!TRADE_MODE_EXCHANGE.equals(mode) && !TRADE_MODE_CONSIGN.equals(mode)) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "流转方式只能是 exchange 或 consign");
        }
        return mode;
    }

    private static String normalizeListingKind(String raw) {
        if (raw == null || raw.isBlank()) {
            return LISTING_KIND_OFFER;
        }
        return raw.strip().toLowerCase(Locale.ROOT);
    }

    private static String assertListingKind(String raw) {
        return assertListingKind(raw, "");
    }

    private static String assertListingKind(String raw, String at) {
        String kind = normalizeListingKind(raw);
        if (!LISTING_KIND_OFFER.equals(kind) && !LISTING_KIND_WANTED.equals(kind)) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "发布类型只能是 offer 或 wanted");
        }
        return kind;
    }

    private static Integer assertAllowSkill(Integer raw) {
        return assertAllowSkill(raw, "");
    }

    private static Integer assertAllowSkill(Integer raw, String at) {
        if (raw == null) {
            return null;
        }
        if (raw != 0 && raw != 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, at + "allowSkill 只能是 0 或 1");
        }
        return raw;
    }

    private static String assertMaxLen(String label, String value, int max) {
        if (value != null && value.length() > max) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + "不能超过 " + max + " 字");
        }
        return trimToNull(value);
    }

    private static List<String> sanitizeImageUrls(List<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return List.of();
        }
        List<String> clean = new ArrayList<>(urls.size());
        for (String url : urls) {
            String value = url == null ? "" : url.strip();
            if (!value.startsWith(UPLOAD_ITEM_PREFIX) || value.contains("..")) {
                throw new BizException(ErrorCode.PARAM_ERROR, "追加图片路径不合法");
            }
            clean.add(value);
        }
        return clean;
    }

    private static BigDecimal normalizePrice(BigDecimal price) {
        return price == null ? null : price.setScale(2, RoundingMode.HALF_UP);
    }

    /** patch 是否至少有一个可写字段非空；全空时不能调用 updateEditableById（会生成空 SET 子句）。 */
    private static boolean hasEditableField(Item patch) {
        return patch.getTitle() != null
                || patch.getCategoryId() != null
                || patch.getConditionLevel() != null
                || patch.getTradeMode() != null
                || patch.getExpectItem() != null
                || patch.getPrice() != null
                || patch.getCampus() != null
                || patch.getTradePlace() != null
                || patch.getDescription() != null
                || patch.getCoverUrl() != null
                || patch.getListingKind() != null
                || patch.getUrgentUntil() != null
                || patch.getPickupFrom() != null
                || patch.getPickupUntil() != null
                || patch.getAllowSkill() != null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 把「逐件图片路径」拍平成一维，供 {@link FileService#deleteQuietly(List)} 批量清理。 */
    private static List<String> flatten(List<List<String>> nested) {
        List<String> flat = new ArrayList<>();
        if (nested == null) {
            return flat;
        }
        for (List<String> row : nested) {
            if (row != null) {
                flat.addAll(row);
            }
        }
        return flat;
    }
}
