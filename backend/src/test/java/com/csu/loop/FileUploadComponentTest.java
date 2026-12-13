package com.csu.loop;

import com.csu.loop.dto.ItemManifestDTO;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.impl.FileServiceImpl;
import com.csu.loop.util.ImageUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 文件上传与图片处理公共组件验收（{@link FileServiceImpl} + {@link ImageUtil}）。
 *
 * <p>直接实例化实现类、把上传根目录指向 JUnit 的 {@link TempDir}，因此无需 Spring 容器与真库，
 * 却完整覆盖手册验收清单：
 * <ol>
 *   <li>5MB 大图 → {@code IMAGE_EXCEEDED}(2001)，且体积校验排在魔数校验之前；</li>
 *   <li>改名 txt 假图片 / 内容与后缀错配 / 非白名单扩展名 → 2001；</li>
 *   <li>合法 jpg → 宽 1200px 主图 + 宽 300px {@code _thumb} 缩略图，小图不放大；</li>
 *   <li>输出 JPEG <b>不含任何 EXIF / COM 元数据</b>；</li>
 *   <li>批量按件切片、路径可访达、批次中途失败零残留、{@code deleteQuietly} 主图缩略图一起删；</li>
 *   <li>清理动作不会被 {@code ../} 穿越骗到上传根目录之外。</li>
 * </ol>
 */
class FileUploadComponentTest {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");
    private static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final String COM_SENTINEL = "SECRET-COMMENT-MARKER-DO-NOT-LEAK";

    @TempDir
    Path tempDir;

    private Path uploadRoot;
    private FileServiceImpl fileService;

    @BeforeEach
    void setUp() {
        uploadRoot = tempDir.resolve("upload-root");
        fileService = new FileServiceImpl(uploadRoot.toString());
    }

    /* ===================== 1. 体积与合法性校验 ===================== */

    @Test
    @DisplayName("单张 5MB 大图 → IMAGE_EXCEEDED(2001)")
    void rejectsOversizedImage() throws IOException {
        // 体积校验必须先于魔数校验：这个 5MB 全零内容并不是合法图片，但错误原因只应指向超限
        MultipartFile huge = new MockMultipartFile("files", "huge.png", "image/png", new byte[5 * 1024 * 1024]);

        assertThatThrownBy(() -> fileService.saveBatchImages(counts(1), List.of(huge)))
                .isInstanceOfSatisfying(BizException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED);
                    assertThat(ex.getErrorCode().getCode()).isEqualTo(2001);
                    assertThat(ex.getErrorCode().getHttpStatus()).isEqualTo(400);
                });
        assertThat(uploadFileCount()).isZero();
    }

    @Test
    @DisplayName("2MB 体积边界：恰好 2MB 放行到魔数校验，超 1 字节即以 2001 拒绝")
    void enforcesTwoMegabyteBoundary() throws IOException {
        // 用错误原因区分「体积校验放行」与「体积校验拦下」，无需构造恰好 2MB 的合法图片
        byte[] exactlyTwoMb = new byte[(int) MAX_BYTES];
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(1), List.of(jpg("edge.jpg", exactlyTwoMb))))
                .isInstanceOfSatisfying(BizException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED);
                    assertThat(ex.getMessage())
                            .as("恰好 2MB 必须通过体积校验，改由魔数拦下")
                            .contains("内容");
                });

        byte[] oneByteOver = new byte[(int) MAX_BYTES + 1];
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(1), List.of(jpg("over.jpg", oneByteOver))))
                .isInstanceOfSatisfying(BizException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED);
                    assertThat(ex.getMessage())
                            .as("超出 1 字节即应由体积校验拦下")
                            .contains("2MB");
                });
        assertThat(uploadFileCount()).isZero();
    }

    @Test
    @DisplayName("改名 txt 假图片 → 2001（扩展名放行、魔数拦下）")
    void rejectsTxtRenamedToJpg() throws IOException {
        MultipartFile fake = new MockMultipartFile("files", "hack.jpg", "image/jpeg",
                "this is definitely not an image".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> fileService.saveBatchImages(counts(1), List.of(fake)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));
        assertThat(uploadFileCount()).isZero();
    }

    @Test
    @DisplayName("PNG 内容伪装成 .jpg / 非白名单扩展名 / 无扩展名 → 2001")
    void rejectsMismatchedContentAndExtension() throws Exception {
        byte[] png = png(80, 80);

        // 内容/后缀错配：魔数能认出来，但格式族与扩展名不符，同样拦下
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(1), List.of(pngFile("photo.jpg", png))))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));

        // 非白名单扩展名
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(1), List.of(pngFile("photo.bmp", png))))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));

        // 完全没有扩展名
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(1), List.of(pngFile("photo", png))))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));

        assertThat(uploadFileCount()).isZero();
    }

    @Test
    @DisplayName("空文件 / 空清单 / 件数与文件数不符 / 单件 0 或 6 张 → 2001")
    void rejectsIllegalBatchShape() throws Exception {
        assertThatThrownBy(() -> fileService.saveBatchImages(null, List.of(pngFile("a.png", png(40, 40)))))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> fileService.saveBatchImages(new ItemManifestDTO(List.of()), List.of()))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(2, 2), List.of(pngFile("a.png", png(40, 40)))))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(0), List.of()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(6), List.of()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));
        assertThatThrownBy(() -> fileService.saveBatchImages(
                new ItemManifestDTO(java.util.Collections.singletonList(null)), List.of()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));

        assertThat(uploadFileCount()).isZero();
    }

    /* ===================== 2. 缩放存储契约 ===================== */

    @Test
    @DisplayName("合法 jpg → 主图宽 1200px + 缩略图宽 300px，落在 /upload/item/{yyyyMM}/ 且目录自动创建")
    void storesMainAt1200AndThumbAt300() throws Exception {
        assertThat(Files.exists(uploadRoot)).as("上传根目录应由服务自动 mkdirs").isFalse();

        byte[] source = jpeg(2400, 1600);
        List<List<String>> staged = fileService.saveBatchImages(counts(1), List.of(jpg("实拍图.jpg", source)));

        String mainUrl = staged.get(0).get(0);
        String month = LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai")).format(MONTH_FMT);
        assertThat(mainUrl)
                .as("相对路径必须是前端可直接访问的 /upload/item/{yyyyMM}/{uuid}.jpg")
                .matches("/upload/item/" + month + "/[0-9a-f]{32}\\.jpg");

        Path mainPath = toDiskPath(mainUrl);
        Path thumbPath = mainPath.resolveSibling(
                mainPath.getFileName().toString().replace(".jpg", ImageUtil.THUMB_SUFFIX + ".jpg"));

        assertThat(mainPath).exists();
        assertThat(thumbPath).exists();
        assertThat(ImageIO.read(mainPath.toFile()).getWidth()).isEqualTo(ImageUtil.MAIN_WIDTH);
        assertThat(ImageIO.read(thumbPath.toFile()).getWidth()).isEqualTo(ImageUtil.THUMB_WIDTH);
        // 等比压缩：2400x1600 → 1200x800 与 300x200，长宽比不变
        assertThat(ImageIO.read(mainPath.toFile()).getHeight()).isEqualTo(800);
        assertThat(ImageIO.read(thumbPath.toFile()).getHeight()).isEqualTo(200);
        assertThat(uploadFileCount()).as("1 张原图应产出主图 + 缩略图共 2 个文件").isEqualTo(2);
    }

    @Test
    @DisplayName("小图只等比不放大：500px 宽原图主图仍 500px")
    void neverUpscalesSmallImages() throws Exception {
        List<List<String>> staged = fileService.saveBatchImages(counts(1),
                List.of(jpg("small.jpg", jpeg(500, 400))));

        Path mainPath = toDiskPath(staged.get(0).get(0));
        Path thumbPath = mainPath.resolveSibling(
                mainPath.getFileName().toString().replace(".jpg", ImageUtil.THUMB_SUFFIX + ".jpg"));
        assertThat(ImageIO.read(mainPath.toFile()).getWidth()).isEqualTo(500);
        assertThat(ImageIO.read(thumbPath.toFile()).getWidth()).isEqualTo(ImageUtil.THUMB_WIDTH);
    }

    @Test
    @DisplayName("PNG 上传也统一落成 .jpg，且透明区压成白底而非黑块")
    void convertsPngToJpgOnWhiteBackground() throws Exception {
        // 全透明 PNG：若直接转 JPEG 会变黑，正确实现应先压白底
        BufferedImage transparent = new BufferedImage(600, 600, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(transparent, "png", out);

        List<List<String>> staged = fileService.saveBatchImages(counts(1),
                List.of(pngFile("透明图.png", out.toByteArray())));

        Path mainPath = toDiskPath(staged.get(0).get(0));
        assertThat(mainPath.getFileName().toString()).endsWith(".jpg");
        Color pixel = new Color(ImageIO.read(mainPath.toFile()).getRGB(10, 10));
        assertThat(pixel.getRed()).as("透明像素应被压成白底").isGreaterThan(240);
        assertThat(pixel.getGreen()).isGreaterThan(240);
        assertThat(pixel.getBlue()).isGreaterThan(240);
    }

    /* ===================== 3. EXIF / 元数据剥离 ===================== */

    @Test
    @DisplayName("输出 JPEG 不残留 EXIF(APP1) 与 COM 元数据")
    void stripsExifAndCommentMetadata() throws Exception {
        byte[] withMetadata = withExifAndComment(jpeg(1800, 1200));

        String sourceText = new String(withMetadata, StandardCharsets.ISO_8859_1);
        assertThat(sourceText).as("测试素材本身必须真的带 EXIF").contains("Exif");
        assertThat(sourceText).as("测试素材本身必须真的带 COM 注释").contains(COM_SENTINEL);

        List<List<String>> staged = fileService.saveBatchImages(counts(1),
                List.of(jpg("带EXIF的实拍图.jpg", withMetadata)));

        Path mainPath = toDiskPath(staged.get(0).get(0));
        Path thumbPath = mainPath.resolveSibling(
                mainPath.getFileName().toString().replace(".jpg", ImageUtil.THUMB_SUFFIX + ".jpg"));

        for (Path produced : List.of(mainPath, thumbPath)) {
            String text = new String(Files.readAllBytes(produced), StandardCharsets.ISO_8859_1);
            assertThat(text).as("%s 不应残留 EXIF 标记", produced.getFileName()).doesNotContain("Exif");
            assertThat(text).as("%s 不应残留 COM 注释", produced.getFileName()).doesNotContain(COM_SENTINEL);
        }
    }

    /* ===================== 4. 批量切片与失败清理 ===================== */

    @Test
    @DisplayName("批量按件切片：2 件（2 张 + 1 张）返回逐件路径集合，文件数与切片严格对应")
    void slicesBatchPerItemAndResolvesPaths() throws Exception {
        List<List<String>> staged = fileService.saveBatchImages(counts(2, 1), List.of(
                pngFile("第一件-甲.png", png(70, 70)),
                pngFile("第一件-乙.png", png(71, 71)),
                jpg("第二件-丙.jpg", jpeg(64, 64))));

        assertThat(staged).hasSize(2);
        assertThat(staged.get(0)).hasSize(2);
        assertThat(staged.get(1)).hasSize(1);

        List<String> all = staged.stream().flatMap(List::stream).toList();
        assertThat(all).allSatisfy(url -> assertThat(url).startsWith("/upload/item/"));
        assertThat(all).doesNotHaveDuplicates();
        assertThat(uploadFileCount()).as("3 张原图 → 3 主图 + 3 缩略图").isEqualTo(6);
        assertThat(all).allSatisfy(url -> assertThat(toDiskPath(url)).exists());
    }

    @Test
    @DisplayName("批次中途某张非法 → 立即回滚本批次已落盘的主图与缩略图，零残留")
    void rollsBackAlreadyStagedFilesWhenLaterImageIsIllegal() throws Exception {
        // 第 1 件合法（2 张），第 2 件中夹一张改名假图 → 前 2 张已落盘也必须被清掉
        assertThatThrownBy(() -> fileService.saveBatchImages(counts(2, 1), List.of(
                pngFile("合法甲.png", png(70, 70)),
                pngFile("合法乙.png", png(71, 71)),
                new MockMultipartFile("files", "伪装图.png", "image/png",
                        "not an image at all".getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IMAGE_EXCEEDED));

        assertThat(uploadFileCount())
                .as("批次失败后不得残留本次已写入的主图与缩略图")
                .isZero();
    }

    @Test
    @DisplayName("deleteQuietly 同时删除主图与 _thumb 缩略图；非 /upload 前缀与 ../ 穿越一律忽略")
    void deleteQuietlyRemovesBothSizesAndIgnoresTraversal() throws Exception {
        // 在根目录之外放一个哨兵文件，验证穿越请求删不到它
        Path outside = tempDir.resolve("outside-sentinel.txt");
        Files.writeString(outside, "must survive", StandardCharsets.UTF_8);

        List<List<String>> staged = fileService.saveBatchImages(counts(1), List.of(pngFile("甲.png", png(50, 50))));
        String mainUrl = staged.get(0).get(0);
        Path mainPath = toDiskPath(mainUrl);
        Path thumbPath = mainPath.resolveSibling(
                mainPath.getFileName().toString().replace(".jpg", ImageUtil.THUMB_SUFFIX + ".jpg"));
        assertThat(mainPath).exists();
        assertThat(thumbPath).exists();

        fileService.deleteQuietly(List.of(
                mainUrl,
                "/upload/../../outside-sentinel.txt",
                "/upload/",
                "C:/Windows/System32/drivers/etc/hosts",
                "not-a-url",
                ""));

        assertThat(mainPath).doesNotExist();
        assertThat(thumbPath).doesNotExist();
        assertThat(outside).as("越出上传根目录的清理请求必须被忽略").exists();

        // 对 null / 空清单静默返回，不抛异常（清理路径上不能覆盖真正的业务错误码）
        fileService.deleteQuietly(null);
        fileService.deleteQuietly(List.of());
    }

    /* ===================== 工具 ===================== */

    private static ItemManifestDTO counts(Integer... imageCounts) {
        return new ItemManifestDTO(List.of(imageCounts));
    }

    private Path toDiskPath(String url) {
        return uploadRoot.resolve(url.substring("/upload/".length()));
    }

    private long uploadFileCount() throws IOException {
        if (!Files.exists(uploadRoot)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(uploadRoot)) {
            return walk.filter(Files::isRegularFile).count();
        }
    }

    private static MultipartFile pngFile(String name, byte[] content) {
        return new MockMultipartFile("files", name, "image/png", content);
    }

    private static MultipartFile jpg(String name, byte[] content) {
        return new MockMultipartFile("files", name, "image/jpeg", content);
    }

    /** 生成纯色 PNG。 */
    private static byte[] png(int width, int height) throws IOException {
        return encode(solid(width, height, Color.BLUE), "png");
    }

    /** 生成纯色 JPEG，体积很小，用于验证尺寸契约。 */
    private static byte[] jpeg(int width, int height) throws IOException {
        return encode(solid(width, height, new Color(200, 90, 40)), "jpg");
    }

    private static BufferedImage solid(int width, int height, Color color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static byte[] encode(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    /**
     * 在 JPEG 的 SOI 之后插入一个最小可解析的 APP1 EXIF 段与一个 COM 注释段。
     *
     * <p>直接用字节拼接而不用 {@code IIOMetadata} 树，是因为这样构造出的素材对实现细节零依赖，
     * 且能稳定断言「输出里确实不存在 Exif 与 COM 标记」。
     */
    private static byte[] withExifAndComment(byte[] plainJpeg) throws IOException {
        // "Exif\0\0" + TIFF 头（MM、42、IFD0 偏移 8）+ 0 个 IFD0 条目 + 结束偏移 0
        byte[] exif = new byte[] {
                'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00
        };
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plainJpeg, 0, 2);
        writeSegment(out, 0xE1, exif);
        writeSegment(out, 0xFE, COM_SENTINEL.getBytes(StandardCharsets.US_ASCII));
        out.write(plainJpeg, 2, plainJpeg.length - 2);
        return out.toByteArray();
    }

    private static void writeSegment(ByteArrayOutputStream out, int marker, byte[] payload) throws IOException {
        int length = payload.length + 2;
        out.write(0xFF);
        out.write(marker);
        out.write((length >> 8) & 0xFF);
        out.write(length & 0xFF);
        out.write(payload);
    }
}
