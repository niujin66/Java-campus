package com.csu.loop;

import com.csu.loop.controller.SpaForwardController;
import com.csu.loop.entity.Category;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.ItemImage;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.CategoryMapper;
import com.csu.loop.mapper.ItemImageMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.method.HandlerMethod;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 上传组件端到端验收：走<b>真实</b> Spring MVC 栈（拦截器 + CSRF + 控制器 + 真实
 * {@code FileServiceImpl} + 真实静态资源映射），只把 Mapper 换成桩，从而无需真库即可断言：
 *
 * <ol>
 *   <li><b>改名 txt 假图片 → HTTP 400 / code 2001</b>（已登录会话下真正打到文件校验层）；</li>
 *   <li><b>合法 1MB+ 真实 JPEG → 落盘宽 1200px 主图 + 宽 300px 缩略图</b>，
 *       且该相对路径能从 {@code /upload/**} <b>原字节取回</b>（证明写盘目录与静态映射一致）；</li>
 *   <li>SPA 回退不会吃掉 {@code /api/**} 与 {@code /upload/**}：同一次运行里
 *       {@code /spa-check-route} 命中回退控制器，而 {@code /upload/**} 与 {@code /api/**} 都不会。</li>
 * </ol>
 *
 * <p>「模拟 DB 异常回滚后磁盘零残留」由 {@code ItemPublishApiTest#databaseFailureCleansUpStagedImages}
 * 覆盖（同一个真实 {@code FileServiceImpl}，只在第 4 次 {@code item_image} 插入时抛
 * {@code DataIntegrityViolationException}）。
 *
 * <p>{@code app.upload-root} 指向 {@code target/e2e-upload}，与生产配置一样只经配置项注入，
 * 不硬编码业务路径。
 */
@SpringBootTest(properties = "app.upload-root=target/e2e-upload")
@AutoConfigureMockMvc
class FileUploadAcceptanceTest {

    private static final Long OWNER_ID = 7L;
    private static final Long CATEGORY_ID = 101L;
    private static final String CSRF = "csrf-token";
    private static final long MAX_BYTES = 2L * 1024 * 1024;

    private static final Path UPLOAD_ROOT = Paths.get("target/e2e-upload").toAbsolutePath().normalize();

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

    private final AtomicLong idSequence = new AtomicLong(3000);

    @BeforeEach
    void setUp() throws IOException {
        clearUploadRoot();
        idSequence.set(3000);

        User user = new User();
        user.setId(OWNER_ID);
        user.setUsername("campuser");
        user.setRealName("瑞同学");
        user.setRole(Const.ROLE_STUDENT);
        user.setCampus("新校区");
        user.setCreditScore(96);
        user.setAuthStatus(1);
        user.setStatus(1);
        user.setAuthPending(0);
        given(userMapper.selectAuthStateById(OWNER_ID)).willReturn(user);
        given(userMapper.selectCreditScoreById(OWNER_ID)).willReturn(96);

        Category category = new Category();
        category.setId(CATEGORY_ID);
        category.setCategoryName("平板与笔记本");
        category.setParentId(1L);
        category.setIsShow(1);
        given(categoryMapper.selectVisibleById(CATEGORY_ID)).willReturn(category);

        given(itemMapper.selectByBatchKey(anyString(), anyLong())).willReturn(List.of());
        given(itemMapper.countActiveAndPendingByOwner(OWNER_ID)).willReturn(0);
        given(itemMapper.insert(any(Item.class))).willAnswer(invocation -> {
            invocation.getArgument(0, Item.class).setId(idSequence.incrementAndGet());
            return 1;
        });
        given(itemImageMapper.insert(any(ItemImage.class))).willReturn(1);
        given(itemImageMapper.selectByItemId(anyLong())).willReturn(List.of());
    }

    /* ============================ 验收 1：假图片 ============================ */

    @Test
    @DisplayName("验收：改名 txt 假图片 → HTTP 400 / code 2001，且磁盘零残留")
    void renamedTxtImageIsRejectedWithHttp400AndCode2001() throws Exception {
        MockMultipartFile fake = new MockMultipartFile("files", "hack.jpg", "image/jpeg",
                "this is plain text renamed to .jpg, definitely not an image".getBytes(StandardCharsets.UTF_8));

        mvc.perform(multipart("/api/item/publish")
                        .file(fake)
                        .param("manifest", singleItemManifest())
                        .header(Const.CSRF_HEADER, CSRF)
                        .session(verifiedStudentSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2001));

        assertThat(regularFileCount()).as("假图片被拒后不得留下任何文件").isZero();
    }

    @Test
    @DisplayName("验收：5MB 大图绕过容器限制直击服务层 → code 2001（体积校验先于魔数校验）")
    void oversizedImageIsRejectedWithCode2001() throws Exception {
        MockMultipartFile huge = new MockMultipartFile("files", "huge.jpg", "image/jpeg",
                new byte[5 * 1024 * 1024]);

        mvc.perform(multipart("/api/item/publish")
                        .file(huge)
                        .param("manifest", singleItemManifest())
                        .header(Const.CSRF_HEADER, CSRF)
                        .session(verifiedStudentSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2001));

        assertThat(regularFileCount()).isZero();
    }

    /* ==================== 验收 2：1200px 主图 + 300px 缩略图 + 可访问 ==================== */

    @Test
    @DisplayName("验收：合法 1MB+ JPEG → 1200px 主图 + 300px 缩略图，且能从 /upload/... 原字节取回")
    void publishesResizedImagesAndServesThemFromUploadPath() throws Exception {
        byte[] photo = largeLegalJpeg();
        assertThat(photo.length)
                .as("样本必须是「接近 2MB 上限的真实大图」")
                .isLessThanOrEqualTo((int) MAX_BYTES)
                .isGreaterThan(900_000);

        mvc.perform(multipart("/api/item/publish")
                        .file(new MockMultipartFile("files", "实拍图.jpg", "image/jpeg", photo))
                        .param("manifest", singleItemManifest())
                        .header(Const.CSRF_HEADER, CSRF)
                        .session(verifiedStudentSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 落库时写入的封面路径必须就是前端可直接访问的相对路径
        ArgumentCaptor<Item> captor = ArgumentCaptor.forClass(Item.class);
        verify(itemMapper).insert(captor.capture());
        String coverUrl = captor.getValue().getCoverUrl();

        String month = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("yyyyMM"));
        assertThat(coverUrl)
                .as("返回前端的必须是 /upload/item/{yyyyMM}/{uuid}.jpg 形式的相对路径")
                .matches("/upload/item/" + month + "/[0-9a-f]{32}\\.jpg");

        Path mainPath = UPLOAD_ROOT.resolve(coverUrl.substring("/upload/".length()));
        Path thumbPath = mainPath.resolveSibling(
                mainPath.getFileName().toString().replace(".jpg", "_thumb.jpg"));
        assertThat(mainPath).exists();
        assertThat(thumbPath).exists();

        BufferedImage mainImage = ImageIO.read(mainPath.toFile());
        BufferedImage thumbImage = ImageIO.read(thumbPath.toFile());
        assertThat(mainImage.getWidth()).as("主图应等比压缩到宽 1200px").isEqualTo(1200);
        assertThat(thumbImage.getWidth()).as("缩略图应等比压缩到宽 300px").isEqualTo(300);
        // 等比：原图 4:3 → 1200x900 与 300x225
        assertThat(mainImage.getHeight()).isEqualTo(900);
        assertThat(thumbImage.getHeight()).isEqualTo(225);

        // 磁盘上只有这一件物品的 1 张原图 → 主图 + 缩略图共 2 个文件
        assertThat(regularFileCount()).isEqualTo(2);

        // 通过真实 /upload/** 静态资源映射取回，字节必须与磁盘一致（证明写盘目录 == 读取目录）
        byte[] servedMain = mvc.perform(get(coverUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("image/jpeg"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(servedMain).isEqualTo(Files.readAllBytes(mainPath));

        String thumbUrl = coverUrl.replace(".jpg", "_thumb.jpg");
        byte[] servedThumb = mvc.perform(get(thumbUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("image/jpeg"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(servedThumb).isEqualTo(Files.readAllBytes(thumbPath));
    }

    /* ==================== 验收 3：/api 与 /upload 不被 SPA 回退拦截 ==================== */

    @Test
    @DisplayName("验收：SPA 回退只吃前端路由，不吃 /api/** 与 /upload/**")
    void spaFallbackDoesNotSwallowApiOrUploadPaths() throws Exception {
        // 前端路由：由 SpaForwardController 接管并转发到 index.html（MockMvc 只记录转发目标，不真正执行）
        MvcResult spa = mvc.perform(get("/spa-check-route")).andReturn();
        assertThat(handlerType(spa))
                .as("前端路由应命中 SPA 回退控制器")
                .isEqualTo(SpaForwardController.class);

        // /upload/**：交给静态资源处理器，不存在的文件是 JSON 404，绝不落到 SPA 控制器
        MvcResult uploadMiss = mvc.perform(get("/upload/item/202612/does-not-exist.jpg")).andReturn();
        assertThat(handlerType(uploadMiss))
                .as("/upload/** 必须交给静态资源处理器，而不是 SPA 回退")
                .isNotEqualTo(SpaForwardController.class);
        assertThat(uploadMiss.getResponse().getStatus()).isEqualTo(404);
        assertThat(uploadMiss.getResponse().getContentAsString()).contains("\"code\":1001");

        // /api/**：未登录时由 LoginInterceptor 返回标准 JSON，同样不落到 SPA 控制器
        MvcResult apiMiss = mvc.perform(get("/api/definitely-not-a-route")).andReturn();
        assertThat(handlerType(apiMiss))
                .as("/api/** 绝不能被 SPA 回退吃掉")
                .isNotEqualTo(SpaForwardController.class);
        assertThat(apiMiss.getResponse().getContentAsString()).contains("\"code\":1002");
    }

    /* ================================ 工具 ================================ */

    /**
     * 取实际处理该请求的 Bean 类型：controller 映射拿到的是包装用的
     * {@link HandlerMethod}，资源处理器则直接是 handler 自身。
     */
    private static Class<?> handlerType(MvcResult result) {
        Object handler = result.getHandler();
        return handler instanceof HandlerMethod method ? method.getBeanType() : handler.getClass();
    }

    private static MockHttpSession verifiedStudentSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER,
                new SessionUser(OWNER_ID, "campuser", "瑞同学", Const.ROLE_STUDENT, "新校区", 1, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }

    /** 单件、单图、exchange 的最小合法 manifest。 */
    private static String singleItemManifest() {
        return """
                {"batchKey":null,"campus":"新校区","tradePlace":"图书馆一楼入口",
                 "pickupFrom":"2026-12-14T09:00:00","pickupUntil":"2026-12-20T21:00:00",
                 "items":[{"title":"上传组件验收用闲置物品","categoryId":101,"conditionLevel":"九成新",
                 "tradeMode":"exchange","price":0,"description":"八成新，功能完好，配件齐全，无磕碰。",
                 "imageCount":1,"listingKind":"offer","allowSkill":1}]}""";
    }

    /**
     * 生成一张体积落在 1MB～2MB 的真实随机噪声 JPEG，逼近「1.2MB 实拍图」的验收样本。
     *
     * <p>从大到小扫描宽度：噪声图几乎不可压缩，尺寸一降体积就跟着降，扫描保证能命中窗口；
     * 万一都没命中，也返回已找到的「合法但偏小」的那张，断言只钉死契约（≤ 2MB）而不依赖具体体积。
     */
    private static byte[] largeLegalJpeg() throws IOException {
        Random random = new Random(20261213L);
        byte[] largestLegal = null;
        for (int width = 2800; width >= 400; width -= 100) {
            byte[] candidate = encodeNoise(width, width * 3 / 4, random);
            if (candidate.length <= MAX_BYTES) {
                largestLegal = candidate;
                if (candidate.length > 900_000) {
                    return candidate;
                }
            }
        }
        assertThat(largestLegal).as("应能生成一张不超过 2MB 的较大真实照片").isNotNull();
        return largestLegal;
    }

    private static byte[] encodeNoise(int width, int height, Random random) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, random.nextInt(0xFFFFFF));
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    private static long regularFileCount() throws IOException {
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
                    // 清理失败不阻断用例
                }
            });
        }
    }
}
