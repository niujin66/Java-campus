package com.csu.loop;

import com.csu.loop.dto.ItemManifestRow;
import com.csu.loop.dto.ItemPublishRequest;
import com.csu.loop.dto.ItemSearchQuery;
import com.csu.loop.dto.ItemUpdateRequest;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.entity.Category;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.ItemImage;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CategoryMapper;
import com.csu.loop.mapper.ItemImageMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.ItemService;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.vo.ItemDetailVO;
import com.csu.loop.vo.ItemSummaryVO;
import com.csu.loop.vo.MyItemVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.sql.DataSource;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 模块（二）闲置物品发布与管理接口验收测试（B03～B07、X02）。
 *
 * <p>覆盖手册验收清单中可确定性断言的条目：
 * 配额 2003 / 寄售价 2002 / 图片 2001 / 信用分与锁定态 2005 / 越权 1003 /
 * 批量发布逐行切片与共享交接信息 / 同一 batchKey 幂等 / 某行缺图整批不落库且 upload 目录零残留 /
 * B04 请求体夹带 status·ownerId·viewCount·createTime·batchKey 一律忽略 / X02 只做逻辑删除。
 *
 * <p>Mapper 全部以 {@code @MockitoBean} 替换，因此本类<b>不需要真库</b>即可跑绿；
 * 真实数据库端到端断言见同文件的 {@link ItemPublishRealDbTest}（需 DB_PASS 环境变量，未设置时自动跳过）。
 *
 * <p>{@code FileService} 用的是<b>真实实现</b>，只是把 {@code app.upload-root} 指到
 * {@code target/test-upload}，用来证明「批量任一件失败时磁盘不留孤儿图片与缩略图」。
 */
@SpringBootTest(properties = "app.upload-root=target/test-upload")
@AutoConfigureMockMvc
class ItemPublishApiTest {

    private static final Long OWNER_ID = 7L;
    private static final Long OTHER_ID = 8L;
    private static final Long CATEGORY_ID = 101L;
    private static final String CSRF = "csrf-token";
    private static final Path UPLOAD_ROOT = Paths.get("target/test-upload");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ItemMapper itemMapper;
    @MockitoBean
    private ItemImageMapper itemImageMapper;
    @MockitoBean
    private CategoryMapper categoryMapper;
    @MockitoBean
    private UserMapper userMapper;
    @MockitoBean
    private StringRedisTemplate redis;
    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    private final AtomicLong idSequence = new AtomicLong(1000);

    /** 用于模拟「批量落库到第 N 张图时数据库异常」的调用计数器。 */
    private int insertedImageCount;

    @BeforeEach
    void setUp() throws IOException {
        clearUploadRoot();
        idSequence.set(1000);
        given(categoryMapper.selectVisibleById(CATEGORY_ID)).willReturn(category(CATEGORY_ID));
        given(itemMapper.selectByBatchKey(anyString(), anyLong())).willReturn(List.of());
        given(itemMapper.countActiveAndPendingByOwner(OWNER_ID)).willReturn(0);
        given(itemImageMapper.selectByItemId(anyLong())).willReturn(List.of());
        given(itemImageMapper.selectByItemIds(any())).willReturn(List.of());
        given(itemMapper.insert(any(Item.class))).willAnswer(invocation -> {
            invocation.getArgument(0, Item.class).setId(idSequence.incrementAndGet());
            return 1;
        });
        given(itemImageMapper.insert(any(ItemImage.class))).willReturn(1);
    }

    /* ============================== B03 正常路径 ============================== */

    @Test
    @DisplayName("B03 批量发布 3 件共享校区/地点/时段，逐行按 imageCount 切片且 sort_no 从 0 起")
    void publishesThreeItemsSharingHandoffInfo() throws Exception {
        stubVerifiedStudent(96);
        String manifest = manifest("batch-key-001",
                row("iPad Air 5 星光色", "exchange", "0", 1),
                row("宿舍护眼台灯", "consign", "200", 2),
                row("考研数学真题册", "exchange", "0", 3));

        mvc.perform(publishRequest(manifest, 6).session(studentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0]").value(1001))
                .andExpect(jsonPath("$.data[2]").value(1003));

        List<Item> items = capturedItems(3);
        assertThat(items).allSatisfy(item -> {
            assertThat(item.getStatus()).isZero();
            assertThat(item.getIsDeleted()).isZero();
            assertThat(item.getViewCount()).isZero();
            assertThat(item.getOwnerId()).isEqualTo(OWNER_ID);
            assertThat(item.getCampus()).isEqualTo("新校区");
            assertThat(item.getTradePlace()).isEqualTo("图书馆一楼入口");
            assertThat(item.getPickupFrom()).isEqualTo(LocalDateTime.of(2026, 12, 14, 9, 0));
            assertThat(item.getPickupUntil()).isEqualTo(LocalDateTime.of(2026, 12, 20, 21, 0));
            assertThat(item.getBatchKey()).isEqualTo("batch-key-001");
        });
        assertThat(items.get(0).getBatchPos()).isEqualTo(1);
        assertThat(items.get(1).getBatchPos()).isEqualTo(2);
        assertThat(items.get(2).getBatchPos()).isEqualTo(3);
        assertThat(items.get(1).getPrice()).isEqualByComparingTo("200.00");

        Map<Long, List<ItemImage>> imagesByItem = capturedImagesByItem();
        assertThat(imagesByItem.get(1001L)).hasSize(1);
        assertThat(imagesByItem.get(1002L)).hasSize(2);
        assertThat(imagesByItem.get(1003L)).hasSize(3);
        for (Item item : items) {
            List<ItemImage> images = imagesByItem.get(item.getId());
            for (int sortNo = 0; sortNo < images.size(); sortNo++) {
                assertThat(images.get(sortNo).getSortNo()).isEqualTo(sortNo);
                assertThat(images.get(sortNo).getImgUrl()).startsWith("/upload/item/");
            }
            // 封面取本行 sort_no=0 的那张，绝不是别行的图
            assertThat(item.getCoverUrl()).isEqualTo(images.get(0).getImgUrl());
        }
        // 三件物品挂的是三组互不相同的图，证明没有错位平铺
        assertThat(imagesByItem.values().stream().flatMap(List::stream).map(ItemImage::getImgUrl).distinct())
                .hasSize(6);
    }

    @Test
    @DisplayName("B03 单件发布：batchKey 与 batchPos 均留 null")
    void singlePublishKeepsBatchColumnsNull() throws Exception {
        stubVerifiedStudent(96);
        String manifest = manifest("ignored-for-single", row("入门级kindle阅读器", "exchange", "0", 1));

        mvc.perform(publishRequest(manifest, 1).session(studentSession()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));

        Item item = capturedItems(1).get(0);
        assertThat(item.getBatchKey()).isNull();
        assertThat(item.getBatchPos()).isNull();
    }

    @Test
    @DisplayName("B03 幂等：同一 batchKey 重复提交不产生第二份物品，也不再写盘")
    void repeatedBatchKeyIsIdempotent() throws Exception {
        stubVerifiedStudent(96);
        Item existing = new Item();
        existing.setId(555L);
        existing.setBatchKey("batch-key-idem");
        given(itemMapper.selectByBatchKey("batch-key-idem", OWNER_ID)).willReturn(List.of(existing));

        mvc.perform(publishRequest(manifest("batch-key-idem",
                row("重复提交的台灯", "exchange", "0", 1),
                row("重复提交的教材", "exchange", "0", 1)), 2).session(studentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0]").value(555));

        verify(itemMapper, never()).insert(any(Item.class));
        verify(itemImageMapper, never()).insert(any(ItemImage.class));
        assertThat(uploadFileCount()).isZero();
    }

    @Test
    @DisplayName("B03 幂等按物主隔离：复用别人的 batchKey 不算命中，必须真落库而不是回别人的 itemIds")
    void batchKeyIdempotencyIsScopedToOwner() throws Exception {
        stubVerifiedStudent(96);
        // 同一 batchKey 已被别人占用：只有不带物主维度的查询才会命中它
        Item othersItem = new Item();
        othersItem.setId(999L);
        othersItem.setOwnerId(OWNER_ID + 1);
        othersItem.setBatchKey("batch-key-idem");
        given(itemMapper.selectByBatchKey("batch-key-idem", OWNER_ID + 1)).willReturn(List.of(othersItem));
        given(itemMapper.selectByBatchKey("batch-key-idem", OWNER_ID)).willReturn(List.of());

        mvc.perform(publishRequest(manifest("batch-key-idem",
                row("同 key 也必须落库的台灯", "exchange", "0", 1),
                row("同 key 也必须落库的教材", "exchange", "0", 1)), 2).session(studentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0]").value(1001));

        verify(itemMapper, times(2)).insert(any(Item.class));
        verify(itemMapper).selectByBatchKey("batch-key-idem", OWNER_ID);
    }

    /* ============================== B03 拒绝路径 ============================== */

    @Test
    @DisplayName("B03 待审+在售已有 8 件时再发 3 件 → 2003，且整批不落库、不写盘")
    void quotaExceededReturns2003() throws Exception {
        stubVerifiedStudent(96);
        given(itemMapper.countActiveAndPendingByOwner(OWNER_ID)).willReturn(8);

        mvc.perform(publishRequest(manifest(null,
                row("第一件闲置物品", "exchange", "0", 1),
                row("第二件闲置物品", "exchange", "0", 1),
                row("第三件闲置物品", "exchange", "0", 1)), 3).session(studentSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2003));

        verify(itemMapper, never()).insert(any(Item.class));
        assertThat(uploadFileCount()).isZero();
    }

    @Test
    @DisplayName("B03 寄售价超同类近 30 天均价 3 倍 → 2002；恰好 3 倍放行；无样本放行")
    void consignPriceAboveTripleAverageReturns2002() throws Exception {
        stubVerifiedStudent(96);
        given(itemMapper.selectConsignAvgPrice(eq(CATEGORY_ID), any(LocalDateTime.class)))
                .willReturn(new BigDecimal("100.00"));

        mvc.perform(publishRequest(manifest(null, row("超标寄售物品", "consign", "300.01", 1)), 1)
                        .session(studentSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2002));

        // 边界：正好等于 3 倍放行
        mvc.perform(publishRequest(manifest(null, row("边界寄售物品", "consign", "300.00", 1)), 1)
                        .session(studentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 同类无样本：放行进待审
        given(itemMapper.selectConsignAvgPrice(eq(CATEGORY_ID), any(LocalDateTime.class))).willReturn(null);
        mvc.perform(publishRequest(manifest(null, row("无样本寄售物品", "consign", "9999.00", 1)), 1)
                        .session(studentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("B03 某行 6 张图 → 2001；声明总数与 files[] 不符 → 2001")
    void imageCountViolationsReturn2001() throws Exception {
        stubVerifiedStudent(96);

        mvc.perform(publishRequest(manifest(null, row("图片超限的物品", "exchange", "0", 6)), 6)
                        .session(studentSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2001));

        mvc.perform(publishRequest(manifest(null,
                row("第一件闲置物品", "exchange", "0", 1),
                row("第二件闲置物品", "exchange", "0", 1)), 3).session(studentSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2001));

        verify(itemMapper, never()).insert(any(Item.class));
    }

    @Test
    @DisplayName("B03 某行缺图（imageCount=0）→ 整批留草稿不落库，upload 目录无残留主图与缩略图")
    void missingImageForOneRowLeavesNoResidue() throws Exception {
        stubVerifiedStudent(96);

        mvc.perform(publishRequest(manifest("batch-key-missing",
                row("有图的完好物品", "exchange", "0", 1),
                row("缺图的物品", "exchange", "0", 0),
                row("另一件有图的物品", "exchange", "0", 1)), 2).session(studentSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2001));

        verify(itemMapper, never()).insert(any(Item.class));
        verify(itemImageMapper, never()).insert(any(ItemImage.class));
        assertThat(uploadFileCount()).as("缺图批次不应在 upload 目录留下任何文件").isZero();
    }

    @Test
    @DisplayName("B03 信用 59 分 → 2005 拒绝；60 分放行")
    void creditScoreGateReturns2005() throws Exception {
        String manifest = manifest(null, row("信用不足时的物品", "exchange", "0", 1));

        stubVerifiedStudent(59);
        mvc.perform(publishRequest(manifest, 1).session(studentSession()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));
        verify(itemMapper, never()).insert(any(Item.class));

        stubVerifiedStudent(60);
        mvc.perform(publishRequest(manifest, 1).session(studentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("B03 加急求购 urgentUntil 已过期或缺省 → 1001")
    void wantedListingRequiresFutureUrgentUntil() throws Exception {
        stubVerifiedStudent(96);
        String expired = manifest(null, wantedRow("过期的加急求购", "2020-01-01T10:00:00"));
        String missing = manifest(null, wantedRow("缺截止时间的加急求购", null));

        mvc.perform(publishRequest(expired, 1).session(studentSession()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        mvc.perform(publishRequest(missing, 1).session(studentSession()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        verify(itemMapper, never()).insert(any(Item.class));
    }

    @Test
    @DisplayName("B03 标题超范围 / 命中违禁词 / 分类已隐藏 → 1001")
    void invalidTitleOrCategoryReturns1001() throws Exception {
        stubVerifiedStudent(96);

        mvc.perform(publishRequest(manifest(null, row("短", "exchange", "0", 1)), 1).session(studentSession()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        mvc.perform(publishRequest(manifest(null, row("出售代考作弊器一台", "exchange", "0", 1)), 1)
                        .session(studentSession()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));

        given(categoryMapper.selectVisibleById(CATEGORY_ID)).willReturn(null);
        mvc.perform(publishRequest(manifest(null, row("分类不可用的物品", "exchange", "0", 1)), 1)
                        .session(studentSession()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    @DisplayName("B03 件数非法（0 / 11 件）→ 1001")
    void invalidItemCountReturns1001() throws Exception {
        stubVerifiedStudent(96);

        mvc.perform(publishRequest(manifest(null), 0).session(studentSession()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));

        String[] eleven = new String[11];
        for (int i = 0; i < eleven.length; i++) {
            eleven[i] = row("批量第十一件物品" + i, "exchange", "0", 1);
        }
        mvc.perform(publishRequest(manifest(null, eleven), 11).session(studentSession()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    @DisplayName("B03 落库中途失败 → 外层 catch 清空本次已暂存的主图与缩略图")
    void databaseFailureCleansUpStagedImages() throws Exception {
        stubVerifiedStudent(96);
        // 注意：本用例为了不连真库把 transactionManager 换成了桩，因此它证明的是
        // 「能感知失败的外层 catch 会删盘」，不是「@Transactional 回滚」。
        // 真正的整批回滚语义由 ItemPublishRealDbTest#failedSecondItemRollsBackTheWholeBatchInRealTransaction
        // （真实事务代理 + 真库唯一键冲突）证明。
        // 前 3 张缩略图/主图插入成功，第 4 次开始模拟 DB 异常（跨到第 2 件物品时炸）
        given(itemImageMapper.insert(any(ItemImage.class))).willAnswer(invocation -> {
            if (insertedImageCount() >= 3) {
                throw new DataIntegrityViolationException("simulated db failure");
            }
            return 1;
        });

        mvc.perform(publishRequest(manifest("batch-key-rollback",
                row("第一件待回滚物品", "exchange", "0", 2),
                row("第二件待回滚物品", "exchange", "0", 2)), 4).session(studentSession()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(3001));

        assertThat(uploadFileCount())
                .as("事务失败后 upload 目录不得残留本次暂存的主图与缩略图")
                .isZero();
    }

    private synchronized int insertedImageCount() {
        return insertedImageCount++;
    }

    /* ========================= B04 / B05 / X02 ========================= */

    @Test
    @DisplayName("B04 请求体夹带 status/ownerId/viewCount/createTime/batchKey 必须被忽略")
    void updateIgnoresForbiddenFields() throws Exception {
        stubVerifiedStudent(96);
        given(itemMapper.selectById(200L)).willReturn(ownedItem(200L, 1));
        given(itemMapper.updateEditableById(any(Item.class))).willReturn(1);

        String body = """
                {"itemId":200,"title":"改名后的闲置物品","status":1,"ownerId":999,"viewCount":999,
                 "createTime":"2020-01-01T00:00:00","batchKey":"hacked-batch","batchPos":9,
                 "lockKind":"order","lockRefId":42,"isDeleted":1}
                """;
        mvc.perform(post("/api/item/update").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(200));

        ArgumentCaptor<Item> patch = ArgumentCaptor.forClass(Item.class);
        verify(itemMapper).updateEditableById(patch.capture());
        Item sent = patch.getValue();
        assertThat(sent.getTitle()).isEqualTo("改名后的闲置物品");
        assertThat(sent.getStatus()).as("status 不可经 B04 改写").isNull();
        assertThat(sent.getViewCount()).as("view_count 不可经 B04 改写").isNull();
        assertThat(sent.getCreateTime()).as("create_time 不可经 B04 改写").isNull();
        assertThat(sent.getBatchKey()).as("batch_key 不可经 B04 改写").isNull();
        assertThat(sent.getBatchPos()).as("batch_pos 不可经 B04 改写").isNull();
        assertThat(sent.getIsDeleted()).as("is_deleted 不可经 B04 改写").isNull();
        assertThat(sent.getLockKind()).as("lock_kind 不可经 B04 改写").isNull();
        // ownerId 只作为 WHERE 归属约束传入，且必须是当前用户自己而不是请求里塞的 999
        assertThat(sent.getOwnerId()).isEqualTo(OWNER_ID);
    }

    @Test
    @DisplayName("B04/B05/X02 非物主 → 1003；锁定中 status=2 → 2005")
    void ownershipAndLockAreEnforced() throws Exception {
        stubVerifiedStudent(96);
        Item others = ownedItem(201L, 1);
        others.setOwnerId(OTHER_ID);
        given(itemMapper.selectById(201L)).willReturn(others);

        mvc.perform(post("/api/item/update").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":201,\"title\":\"越权改名\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
        mvc.perform(post("/api/item/offShelf").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":201}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
        mvc.perform(post("/api/item/delete").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":201}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));

        Item locked = ownedItem(202L, 2);
        given(itemMapper.selectById(202L)).willReturn(locked);
        mvc.perform(post("/api/item/update").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":202,\"title\":\"锁定改名\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(2005));
        mvc.perform(post("/api/item/offShelf").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":202}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(2005));
        mvc.perform(post("/api/item/delete").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":202}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(2005));

        verify(itemMapper, never()).updateEditableById(any(Item.class));
        verify(itemMapper, never()).updateStatusGuarded(anyLong(), anyLong(), anyInt(), anyInt());
        verify(itemMapper, never()).markDeletedGuarded(anyLong(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("B04/B05/X02 已完成 status=3 同样 2005（终态不可再动物品）")
    void completedItemRejectsAllWrites() throws Exception {
        stubVerifiedStudent(96);
        given(itemMapper.selectById(203L)).willReturn(ownedItem(203L, 3));

        mvc.perform(post("/api/item/offShelf").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":203}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(2005));
        mvc.perform(post("/api/item/delete").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":203}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(2005));
    }

    @Test
    @DisplayName("B05 下架写 status=4 并清推荐缓存；X02 只置 is_deleted=1，绝不物理删除")
    void offShelfAndDeleteOnlyTouchFlags() throws Exception {
        stubVerifiedStudent(96);
        given(itemMapper.selectById(204L)).willReturn(ownedItem(204L, 1));
        given(itemMapper.updateStatusGuarded(204L, OWNER_ID, 1, 4)).willReturn(1);
        given(itemMapper.selectById(205L)).willReturn(ownedItem(205L, 1));
        given(itemMapper.markDeletedGuarded(205L, OWNER_ID, 1)).willReturn(1);

        mvc.perform(post("/api/item/offShelf").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":204}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(204));
        verify(redis, atLeastOnce()).delete("rec:user:" + OWNER_ID);

        mvc.perform(post("/api/item/delete").session(studentSession()).header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":205}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(205));
        verify(itemMapper, times(1)).markDeletedGuarded(205L, OWNER_ID, 1);
        // 全工程不存在物理删除入口：ItemMapper 只有 selectById/insert/updateById/…，没有任何 delete 方法
        assertThat(ItemMapper.class.getMethods())
                .extracting(Method::getName)
                .as("ItemMapper 不得提供物理删除方法（只有 markDeletedGuarded 做逻辑删除）")
                .doesNotContain("delete", "deleteById", "remove", "removeById", "physicalDelete");
    }

    /* ============================== B06 / B07 ============================== */

    @Test
    @DisplayName("B06 我的闲置：分页 + 同批在售余量 + 图片回填，且只查本人物品")
    void myItemsReturnsBatchRemaining() throws Exception {
        stubVerifiedStudent(96);
        MyItemVO vo = new MyItemVO();
        vo.setId(301L);
        vo.setTitle("我的台灯");
        vo.setStatus(1);
        vo.setBatchKey("batch-key-mine");
        vo.setBatchPos(2);
        vo.setLockKind("order");
        vo.setLockRefId(9001L);
        given(itemMapper.countMyItems(OWNER_ID, 1, "batch-key-mine")).willReturn(1L);
        given(itemMapper.selectMyItems(eq(OWNER_ID), eq(1), eq("batch-key-mine"), anyLong(), anyInt()))
                .willReturn(new ArrayList<>(List.of(vo)));
        given(itemMapper.countBatchRemaining("batch-key-mine")).willReturn(2);
        ItemImage image = new ItemImage();
        image.setItemId(301L);
        image.setImgUrl("/upload/item/202612/a.jpg");
        image.setSortNo(0);
        given(itemImageMapper.selectByItemIds(any())).willReturn(List.of(image));

        mvc.perform(get("/api/item/my").session(studentSession())
                        .param("status", "1").param("batchKey", "batch-key-mine").param("page", "1")
                        .param("pageSize", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(12))
                .andExpect(jsonPath("$.data.list[0].batchRemaining").value(2))
                .andExpect(jsonPath("$.data.list[0].lockKind").value("order"))
                .andExpect(jsonPath("$.data.list[0].lockRefId").value(9001))
                .andExpect(jsonPath("$.data.list[0].images[0]").value("/upload/item/202612/a.jpg"));

        verify(itemMapper).selectMyItems(OWNER_ID, 1, "batch-key-mine", 0, 12);
    }

    @Test
    @DisplayName("B07 待审物品他人访问 → 1003；本人可见；在售公开可见且异步自增浏览数")
    void detailVisibilityRules() throws Exception {
        stubVerifiedStudent(96);
        ItemDetailVO pending = detail(401L, OTHER_ID, 0);
        given(itemMapper.selectDetailById(401L)).willReturn(pending);
        mvc.perform(get("/api/item/detail").param("id", "401"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));

        ItemDetailVO mine = detail(402L, OWNER_ID, 0);
        given(itemMapper.selectDetailById(402L)).willReturn(mine);
        mvc.perform(get("/api/item/detail").param("id", "402").session(studentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mine").value(true))
                .andExpect(jsonPath("$.data.isDeleted").doesNotExist());

        ItemDetailVO onSale = detail(403L, OTHER_ID, 1);
        onSale.setBatchKey("batch-key-detail");
        given(itemMapper.selectDetailById(403L)).willReturn(onSale);
        given(itemMapper.countBatchRemaining("batch-key-detail")).willReturn(1);
        mvc.perform(get("/api/item/detail").param("id", "403"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mine").value(false))
                .andExpect(jsonPath("$.data.batchRemaining").value(1))
                .andExpect(jsonPath("$.data.ownerName").value("林同学"))
                .andExpect(jsonPath("$.data.ownerCredit").value(92));
        // 浏览计数异步自增，失败也不阻断详情
        verify(itemMapper, timeout(3000)).incrementViewCount(403L);
    }

    @Test
    @DisplayName("B07 未登录访问已下架物品 → 1003；已逻辑删除 → 1003")
    void detailHidesOffShelfAndDeletedFromStrangers() throws Exception {
        stubVerifiedStudent(96);
        given(itemMapper.selectDetailById(404L)).willReturn(detail(404L, OTHER_ID, 4));
        mvc.perform(get("/api/item/detail").param("id", "404"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));

        ItemDetailVO deleted = detail(405L, OWNER_ID, 1);
        deleted.setIsDeleted(1);
        given(itemMapper.selectDetailById(405L)).willReturn(deleted);
        mvc.perform(get("/api/item/detail").param("id", "405").session(studentSession()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
    }

    /* ================================ 工具 ================================ */

    private void stubVerifiedStudent(int creditScore) {
        User user = new User();
        user.setId(OWNER_ID);
        user.setUsername("campuser");
        user.setRealName("瑞同学");
        user.setRole(Const.ROLE_STUDENT);
        user.setCampus("新校区");
        user.setCreditScore(creditScore);
        user.setAuthStatus(1);
        user.setStatus(1);
        user.setAuthPending(0);
        given(userMapper.selectAuthStateById(OWNER_ID)).willReturn(user);
        given(userMapper.selectCreditScoreById(OWNER_ID)).willReturn(creditScore);
    }

    private static MockHttpSession studentSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER,
                new SessionUser(OWNER_ID, "campuser", "瑞同学", Const.ROLE_STUDENT, "新校区", 1, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }

    private static Category category(Long id) {
        Category category = new Category();
        category.setId(id);
        category.setCategoryName("平板与笔记本");
        category.setParentId(1L);
        category.setIsShow(1);
        return category;
    }

    private static Item ownedItem(Long id, int status) {
        Item item = new Item();
        item.setId(id);
        item.setOwnerId(OWNER_ID);
        item.setTitle("原有标题");
        item.setCategoryId(CATEGORY_ID);
        item.setTradeMode("exchange");
        item.setStatus(status);
        item.setIsDeleted(0);
        item.setViewCount(0);
        return item;
    }

    private static ItemDetailVO detail(Long id, Long ownerId, int status) {
        ItemDetailVO vo = new ItemDetailVO();
        vo.setId(id);
        vo.setOwnerId(ownerId);
        vo.setTitle("详情物品");
        vo.setStatus(status);
        vo.setIsDeleted(0);
        vo.setOwnerName("林同学");
        vo.setOwnerCredit(92);
        return vo;
    }

    static String row(String title, String tradeMode, String price, int imageCount) {
        return """
                {"title":"%s","categoryId":101,"conditionLevel":"九成新","tradeMode":"%s",
                 "expectItem":"Kindle","price":%s,"description":"八成新，功能完好，配件齐全，无磕碰。",
                 "imageCount":%d,"listingKind":"offer","allowSkill":1}""".formatted(title, tradeMode, price, imageCount);
    }

    static String wantedRow(String title, String urgentUntil) {
        return """
                {"title":"%s","categoryId":101,"conditionLevel":"不限","tradeMode":"exchange",
                 "price":0,"description":"急收一台，价格好商量，校内面交。","imageCount":1,
                 "listingKind":"wanted","urgentUntil":%s,"allowSkill":0}"""
                .formatted(title, urgentUntil == null ? "null" : "\"" + urgentUntil + "\"");
    }

    static String manifest(String batchKey, String... rows) {
        return """
                {"batchKey":%s,"campus":"新校区","tradePlace":"图书馆一楼入口",
                 "pickupFrom":"2026-12-14T09:00:00","pickupUntil":"2026-12-20T21:00:00",
                 "items":[%s]}"""
                .formatted(batchKey == null ? "null" : "\"" + batchKey + "\"", String.join(",", rows));
    }

    /**
     * B03 multipart 请求：{@code manifest} 必须以<b>普通表单字段</b>提交（不带 filename）。
     *
     * <p>这不是测试技巧而是真实契约：Servlet 规范下带 filename 的 part 走
     * {@code request.getParts()}，{@code request.getParameter("manifest")} 会返回 null，
     * 而 {@code MockMultipartHttpServletRequest} 同样对「已作为文件注册的同名参数」返回 null。
     * 前端用 {@code FormData.append('manifest', json)} 正是普通字段语义。
     */
    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder
    publishRequest(String manifestJson, int fileCount) throws IOException {
        var builder = multipart("/api/item/publish");
        builder.param("manifest", manifestJson);
        for (int i = 0; i < fileCount; i++) {
            builder.file(new MockMultipartFile("files", "photo" + i + ".png", "image/png",
                    pngBytes(40 + i)));
        }
        builder.header(Const.CSRF_HEADER, CSRF);
        return builder;
    }

    static byte[] pngBytes(int size) throws IOException {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.BLUE);
        graphics.fillRect(0, 0, size, size);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private List<Item> capturedItems(int expected) {
        ArgumentCaptor<Item> captor = ArgumentCaptor.forClass(Item.class);
        verify(itemMapper, times(expected)).insert(captor.capture());
        return captor.getAllValues();
    }

    private Map<Long, List<ItemImage>> capturedImagesByItem() {
        ArgumentCaptor<ItemImage> captor = ArgumentCaptor.forClass(ItemImage.class);
        verify(itemImageMapper, times(6)).insert(captor.capture());
        List<ItemImage> all = captor.getAllValues();
        Map<Long, List<ItemImage>> grouped = new LinkedHashMap<>();
        for (ItemImage image : all) {
            grouped.computeIfAbsent(image.getItemId(), key -> new ArrayList<>()).add(image);
        }
        grouped.values().forEach(list -> list.sort(Comparator.comparing(ItemImage::getSortNo)));
        return grouped;
    }

    private static long uploadFileCount() throws IOException {
        if (!Files.exists(UPLOAD_ROOT)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(UPLOAD_ROOT)) {
            return walk.filter(Files::isRegularFile).count();
        }
    }

    private static void clearUploadRoot() throws IOException {
        if (!Files.exists(UPLOAD_ROOT)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(UPLOAD_ROOT)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 测试清理失败不阻断用例
                }
            });
        }
    }
}

/**
 * 模块（二）真实 MySQL 端到端验收。
 *
 * <p>与 {@link ItemPublishApiTest} 不同，本类<b>不替换任何 Mapper</b>，直接打本机
 * {@code campus_loop} 库，用来给出「贴真实输出」所需的可观察证据：
 * <ul>
 *   <li>批量 3 件共享校区 / 地点 / 时段，逐件 {@code sort_no} 从 0 起、封面取本行第 1 张；</li>
 *   <li>同一 batchKey 重复提交不产生第二份物品；</li>
 *   <li>配额 2003 / 寄售价 2002 的触发以真实均值为准；</li>
 *   <li>X02 逻辑删除后<b>首页检索与 B06 都查不到，但库内该行仍在且 is_deleted=1</b>；</li>
 *   <li>锁定 status=2 物品调 B04/B05/X02 全部 2005；</li>
 *   <li>某行缺图整批不落库，upload 目录零残留；</li>
 *   <li>B04 编辑不改写 create_time（不擦亮排名）。</li>
 * </ul>
 *
 * <p>需要环境变量 {@code DB_PASS}（本机 MySQL root 口令）。
 * 未设置时整类自动跳过，因此 {@code mvn test} 在无库环境仍全绿。
 *
 * <p>测试自建数据一律以 {@code IT-真库验收-} 开头，并在每个用例前后按该前缀物理清理——
 * 这是<b>测试夹具清理</b>，与「应用代码禁止物理删除 item」的约束不冲突。
 */
@SpringBootTest(properties = "app.upload-root=target/test-upload-realdb")
@EnabledIfEnvironmentVariable(named = "DB_PASS", matches = ".+")
class ItemPublishRealDbTest {

    private static final String TITLE_PREFIX = "IT-真库验收-";
    /** sql/data.sql 里的已认证学生 student01，credit_score=96。 */
    private static final Long OWNER_ID = 5L;
    private static final Long CATEGORY_ID = 101L;
    private static final String CAMPUS = "新校区";
    private static final String TRADE_PLACE = "图书馆一楼入口";
    private static final Path UPLOAD_ROOT = Paths.get("target/test-upload-realdb");

    @Autowired
    private ItemService itemService;
    @Autowired
    private ItemMapper itemMapper;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private ObjectMapper objectMapper;

    private SessionUser owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = new SessionUser(OWNER_ID, "student01", "瑞同学", Const.ROLE_STUDENT, CAMPUS, 1, 1);
        clearUploadRoot();
        purgeFixtures();
    }

    @AfterEach
    void tearDown() throws Exception {
        purgeFixtures();
    }

    @Test
    @DisplayName("B03 真库：批量 3 件共享交接信息，sort_no 从 0 起且封面为本行第 1 张")
    void batchOfThreePersistsSharingHandoffAndPerRowImages() throws Exception {
        String batchKey = "it-realdb-batch-" + System.nanoTime();
        List<Long> ids = itemService.publish(owner, ItemPublishApiTest.manifest(batchKey,
                ItemPublishApiTest.row(TITLE_PREFIX + "平板电脑", "exchange", "0", 1),
                ItemPublishApiTest.row(TITLE_PREFIX + "护眼台灯", "consign", "200", 2),
                ItemPublishApiTest.row(TITLE_PREFIX + "考研真题", "exchange", "0", 3)), files(6));

        assertThat(ids).hasSize(3);
        List<Map<String, Object>> items = query(
                "SELECT id, owner_id, campus, trade_place, pickup_from, pickup_until, batch_key, batch_pos,"
                        + " status, is_deleted, cover_url, price FROM `item` WHERE batch_key = ? ORDER BY batch_pos",
                batchKey);
        assertThat(items).hasSize(3);
        for (int i = 0; i < 3; i++) {
            Map<String, Object> item = items.get(i);
            assertThat(asInt(item.get("owner_id"))).isEqualTo(OWNER_ID.intValue());
            assertThat(asString(item.get("campus"))).isEqualTo(CAMPUS);
            assertThat(asString(item.get("trade_place"))).isEqualTo(TRADE_PLACE);
            assertThat(asDateTime(item.get("pickup_from"))).isEqualTo(LocalDateTime.of(2026, 12, 14, 9, 0));
            assertThat(asDateTime(item.get("pickup_until"))).isEqualTo(LocalDateTime.of(2026, 12, 20, 21, 0));
            assertThat(asInt(item.get("batch_pos"))).isEqualTo(i + 1);
            assertThat(asInt(item.get("status"))).isZero();
            assertThat(asInt(item.get("is_deleted"))).isZero();
            assertThat(asString(item.get("cover_url"))).startsWith("/upload/item/");
        }
        assertThat((BigDecimal) items.get(1).get("price")).isEqualByComparingTo("200.00");

        int[] expectedImages = {1, 2, 3};
        List<String> allUrls = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            List<Map<String, Object>> images = query(
                    "SELECT img_url, sort_no FROM `item_image` WHERE item_id = ? ORDER BY sort_no", ids.get(i));
            assertThat(images).hasSize(expectedImages[i]);
            for (int sortNo = 0; sortNo < images.size(); sortNo++) {
                assertThat(asInt(images.get(sortNo).get("sort_no"))).isEqualTo(sortNo);
                allUrls.add(asString(images.get(sortNo).get("img_url")));
            }
            assertThat(asString(items.get(i).get("cover_url")))
                    .as("封面必须是本行 sort_no=0 的图，不能取到别行的图")
                    .isEqualTo(asString(images.get(0).get("img_url")));
        }
        assertThat(allUrls).doesNotHaveDuplicates().hasSize(6);
        // 6 张主图 + 6 张缩略图都已落盘
        assertThat(uploadFileCount()).isEqualTo(12);
    }

    @Test
    @DisplayName("B03 真库幂等：同一 batchKey 重复提交不产生第二份物品")
    void repeatedBatchKeyDoesNotInsertTwice() throws Exception {
        String batchKey = "it-realdb-idem-" + System.nanoTime();
        String manifest = ItemPublishApiTest.manifest(batchKey,
                ItemPublishApiTest.row(TITLE_PREFIX + "幂等甲", "exchange", "0", 1),
                ItemPublishApiTest.row(TITLE_PREFIX + "幂等乙", "exchange", "0", 1));

        List<Long> first = itemService.publish(owner, manifest, files(2));
        List<Long> second = itemService.publish(owner, manifest, files(2));

        assertThat(second).isEqualTo(first);
        assertThat(query("SELECT id FROM `item` WHERE batch_key = ?", batchKey)).hasSize(2);
    }

    @Test
    @DisplayName("B03 真库事务：批量第 2 件撞唯一键失败 → 已写入的第 1 件一并回滚（证明 @Transactional 代理真的生效）")
    void failedSecondItemRollsBackTheWholeBatchInRealTransaction() throws Exception {
        String batchKey = "it-realdb-rollback-" + System.nanoTime();
        // 预置一行占住 (batch_key, batch_pos=2)，让批量的第 2 件必然撞 uk_item_batch_pos
        update("INSERT INTO `item` (owner_id, title, category_id, trade_mode, price, campus, status,"
                        + " is_deleted, listing_kind, allow_skill, batch_key, batch_pos)"
                        + " VALUES (?, ?, ?, 'exchange', 0, ?, 1, 0, 'offer', 0, ?, 2)",
                OWNER_ID, TITLE_PREFIX + "占位行", CATEGORY_ID, CAMPUS, batchKey);

        String json = ItemPublishApiTest.manifest(batchKey,
                ItemPublishApiTest.row(TITLE_PREFIX + "回滚甲", "exchange", "0", 1),
                ItemPublishApiTest.row(TITLE_PREFIX + "回滚乙", "exchange", "0", 1),
                ItemPublishApiTest.row(TITLE_PREFIX + "回滚丙", "exchange", "0", 1));
        ItemPublishRequest manifest = objectMapper.readValue(json, ItemPublishRequest.class);

        // 直接调 doPublish 以绕开幂等预检，专门验证事务边界本身
        // doPublish 保持「扁平路径 + 逐行 imageCount 切片」既有契约：3 件各 1 张，共 3 个路径
        assertThatThrownBy(() -> itemService.doPublish(owner, manifest, manifest.getItems(),
                List.of("/upload/item/202612/rb1.jpg",
                        "/upload/item/202612/rb2.jpg",
                        "/upload/item/202612/rb3.jpg"),
                batchKey))
                .isInstanceOf(RuntimeException.class);

        assertThat(query("SELECT batch_pos FROM `item` WHERE batch_key = ?", batchKey))
                .as("只有预置的 batch_pos=2 幸存，第 1 件的插入必须已被事务回滚")
                .hasSize(1)
                .allSatisfy(row -> assertThat(asInt(row.get("batch_pos"))).isEqualTo(2));
    }

    @Test
    @DisplayName("B03 真库配额：已有 10 件待审+在售时再发 1 件 → 2003 且不落库")
    void quotaCountsRealRows() throws Exception {
        for (int i = 0; i < 10; i++) {
            insertFixtureItem(TITLE_PREFIX + "配额占位" + i, 1, "exchange", BigDecimal.ZERO);
        }
        String manifest = ItemPublishApiTest.manifest(null,
                ItemPublishApiTest.row(TITLE_PREFIX + "超额一件", "exchange", "0", 1));

        assertThatThrownBy(() -> itemService.publish(owner, manifest, files(1)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.QUOTA_EXCEEDED));
        assertThat(query("SELECT id FROM `item` WHERE title = ?", TITLE_PREFIX + "超额一件")).isEmpty();
    }

    @Test
    @DisplayName("B03 真库价格：以真实同类均价 3 倍为界，超一分钱 → 2002，恰好 3 倍放行")
    void consignPriceBoundaryUsesRealAverage() throws Exception {
        insertFixtureItem(TITLE_PREFIX + "均价样本", 1, "consign", new BigDecimal("100.00"));
        BigDecimal average = itemMapper.selectConsignAvgPrice(CATEGORY_ID,
                LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusDays(30));
        assertThat(average).as("真库近 30 天同类寄售均价").isNotNull();
        BigDecimal cap = average.multiply(BigDecimal.valueOf(3)).setScale(2, RoundingMode.HALF_UP);

        String over = ItemPublishApiTest.manifest(null,
                ItemPublishApiTest.row(TITLE_PREFIX + "超价一件", "consign", cap.add(new BigDecimal("0.01")).toPlainString(), 1));
        assertThatThrownBy(() -> itemService.publish(owner, over, files(1)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.PRICE_INVALID));

        String onCap = ItemPublishApiTest.manifest(null,
                ItemPublishApiTest.row(TITLE_PREFIX + "边界一件", "consign", cap.toPlainString(), 1));
        assertThat(itemService.publish(owner, onCap, files(1))).hasSize(1);
    }

    @Test
    @DisplayName("X02 真库：逻辑删除后首页与 B06 都查不到，但库内该行仍在且 is_deleted=1")
    void logicalDeleteHidesFromHomeAndMyItemsButKeepsTheRow() throws Exception {
        String title = TITLE_PREFIX + "下架删除样本";
        long itemId = itemService.publish(owner, ItemPublishApiTest.manifest(null,
                ItemPublishApiTest.row(title, "exchange", "0", 1)), files(1)).get(0);
        update("UPDATE `item` SET status = 1 WHERE id = ?", itemId);

        assertThat(homeIds(title)).as("在售状态应能被首页检索到").contains(itemId);
        assertThat(itemService.myItems(owner, null, null, new PageQuery()).getList())
                .extracting(MyItemVO::getId).contains(itemId);

        itemService.delete(owner, itemId);

        assertThat(homeIds(title)).as("逻辑删除后首页检索不到").doesNotContain(itemId);
        assertThat(itemService.myItems(owner, null, null, new PageQuery()).getList())
                .as("逻辑删除后 B06 查不到").extracting(MyItemVO::getId).doesNotContain(itemId);

        Map<String, Object> row = query("SELECT is_deleted, status FROM `item` WHERE id = ?", itemId).get(0);
        assertThat(asInt(row.get("is_deleted"))).as("库内 is_deleted 必须为 1").isEqualTo(1);
        assertThat(asInt(row.get("status"))).as("逻辑删除不改 status").isEqualTo(1);
    }

    @Test
    @DisplayName("B04/B05/X02 真库：锁定 status=2 物品一律 2005，且库内状态不被改动")
    void lockedItemRejectsEveryWriteWith2005() throws Exception {
        long itemId = insertFixtureItem(TITLE_PREFIX + "锁定样本", 2, "exchange", BigDecimal.ZERO);

        ItemUpdateRequest request = new ItemUpdateRequest();
        request.setItemId(itemId);
        request.setTitle(TITLE_PREFIX + "锁定后被改名");

        assertThatThrownBy(() -> itemService.update(owner, request))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.STATUS_NOT_ALLOWED));
        assertThatThrownBy(() -> itemService.offShelf(owner, itemId))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.STATUS_NOT_ALLOWED));
        assertThatThrownBy(() -> itemService.delete(owner, itemId))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.STATUS_NOT_ALLOWED));

        Map<String, Object> row = query("SELECT title, status, is_deleted FROM `item` WHERE id = ?", itemId).get(0);
        assertThat(asInt(row.get("status"))).isEqualTo(2);
        assertThat(asInt(row.get("is_deleted"))).isZero();
        assertThat(asString(row.get("title"))).isEqualTo(TITLE_PREFIX + "锁定样本");
    }

    @Test
    @DisplayName("B03 真库：某行缺图 → 整批不落库，upload 目录无本次残留主图与缩略图")
    void missingImageLeavesNoResidueOnDisk() throws Exception {
        String batchKey = "it-realdb-missing-" + System.nanoTime();
        long before = uploadFileCount();

        String manifest = ItemPublishApiTest.manifest(batchKey,
                ItemPublishApiTest.row(TITLE_PREFIX + "有图甲", "exchange", "0", 1),
                ItemPublishApiTest.row(TITLE_PREFIX + "缺图乙", "exchange", "0", 0),
                ItemPublishApiTest.row(TITLE_PREFIX + "有图丙", "exchange", "0", 1));

        assertThatThrownBy(() -> itemService.publish(owner, manifest, files(2)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));

        assertThat(query("SELECT id FROM `item` WHERE batch_key = ?", batchKey)).isEmpty();
        assertThat(uploadFileCount()).as("upload 目录不得残留本次暂存文件").isEqualTo(before);
    }

    @Test
    @DisplayName("B04 真库：编辑改写白名单字段但不改 create_time（不擦亮排名）")
    void updateNeverTouchesCreateTime() throws Exception {
        long itemId = itemService.publish(owner, ItemPublishApiTest.manifest(null,
                ItemPublishApiTest.row(TITLE_PREFIX + "擦亮样本", "exchange", "0", 1)), files(1)).get(0);
        LocalDateTime createdBefore = asDateTime(
                query("SELECT create_time FROM `item` WHERE id = ?", itemId).get(0).get("create_time"));

        ItemUpdateRequest request = new ItemUpdateRequest();
        request.setItemId(itemId);
        request.setTitle(TITLE_PREFIX + "擦亮样本已改名");
        request.setTradeMode("consign");
        request.setPrice(new BigDecimal("50"));
        itemService.update(owner, request);

        Map<String, Object> row = query(
                "SELECT title, price, trade_mode, create_time FROM `item` WHERE id = ?", itemId).get(0);
        assertThat(asString(row.get("title"))).isEqualTo(TITLE_PREFIX + "擦亮样本已改名");
        assertThat(asString(row.get("trade_mode"))).isEqualTo("consign");
        assertThat((BigDecimal) row.get("price")).isEqualByComparingTo("50.00");
        assertThat(asDateTime(row.get("create_time")))
                .as("B04 绝不能改写 create_time")
                .isEqualTo(createdBefore);
    }

    /* ================================ 工具 ================================ */

    private List<Long> homeIds(String keyword) {
        ItemSearchQuery query = new ItemSearchQuery();
        query.setKeyword(keyword);
        // 与 B27 新签名对齐：本用例标题不含 % / _，直接以关键字作为 LIKE 模式。
        return itemMapper.searchDynamic(query, keyword.trim(), null, 0L, 100, query.resolvedOrderBySql()).stream()
                .map(ItemSummaryVO::getId).toList();
    }

    private List<MultipartFile> files(int count) throws IOException {
        List<MultipartFile> files = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            files.add(new MockMultipartFile("files", "real-" + i + ".png", "image/png",
                    ItemPublishApiTest.pngBytes(60 + i)));
        }
        return files;
    }

    private long insertFixtureItem(String title, int status, String tradeMode, BigDecimal price) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO `item` (owner_id, title, category_id, trade_mode, price, campus, status,"
                             + " is_deleted, listing_kind, allow_skill) VALUES (?, ?, ?, ?, ?, ?, ?, 0, 'offer', 0)",
                     Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, OWNER_ID);
            statement.setString(2, title);
            statement.setLong(3, CATEGORY_ID);
            statement.setString(4, tradeMode);
            statement.setBigDecimal(5, price);
            statement.setString(6, CAMPUS);
            statement.setInt(7, status);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private List<Map<String, Object>> query(String sql, Object... params) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<Map<String, Object>> rows = new ArrayList<>();
                var meta = resultSet.getMetaData();
                while (resultSet.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int column = 1; column <= meta.getColumnCount(); column++) {
                        row.put(meta.getColumnLabel(column).toLowerCase(java.util.Locale.ROOT),
                                resultSet.getObject(column));
                    }
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private void update(String sql, Object... params) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            statement.executeUpdate();
        }
    }

    private static void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            statement.setObject(i + 1, params[i]);
        }
    }

    private static int asInt(Object value) {
        return ((Number) value).intValue();
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static LocalDateTime asDateTime(Object value) {
        if (value instanceof LocalDateTime localDateTime) {
            return localDateTime;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        return null;
    }

    private static long uploadFileCount() throws IOException {
        if (!Files.exists(UPLOAD_ROOT)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(UPLOAD_ROOT)) {
            return walk.filter(Files::isRegularFile).count();
        }
    }

    private static void clearUploadRoot() throws IOException {
        if (!Files.exists(UPLOAD_ROOT)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(UPLOAD_ROOT)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 测试清理失败不阻断用例
                }
            });
        }
    }

    /** 测试夹具清理：只删本类以 IT-真库验收- 前缀自建的行（item_image 由外键级联删除）。 */
    private void purgeFixtures() throws SQLException {
        update("DELETE FROM `item` WHERE title LIKE ?", TITLE_PREFIX + "%");
    }
}
