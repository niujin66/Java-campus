package com.csu.loop.util;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import net.coobird.thumbnailator.Thumbnails;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * 图片「扩展名 + 文件头魔数」双校验及等比压缩存储工具。
 *
 * <h2>双层校验（对齐 B03 验收项「改名 txt 假图片返回 2001」）</h2>
 * <ol>
 *   <li>{@link #extractSafeExt(String)} 只放行 {@code jpg/jpeg/png/webp} 扩展名；</li>
 *   <li>{@link #verifyMagic(String, byte[])} 读取文件头魔数，并要求<b>魔数与扩展名互相一致</b>——
 *       因此 {@code hack.txt} 改名成 {@code hack.jpg} 会被第一层放行、被第二层拦下；
 *       而「PNG 内容伪装成 .jpg」这类<b>错配</b>同样被拦下，不会存成一张骗过后缀的图。</li>
 * </ol>
 *
 * <h2>压缩与元数据剥离</h2>
 * <p>{@link #compressToJpg(byte[], int, Path)} 先由 {@code ImageIO} 解码为内存 {@link BufferedImage}，
 * 再重绘到一张全新的 {@code TYPE_INT_RGB} 位图上交给 Thumbnailator 输出 JPEG。重绘这一步同时达成两件事：
 * <ul>
 *   <li><b>剥离 EXIF / GPS / ICC 等全部元数据</b>——不透明像素被重绘，元数据容器在源头就不参与写出，
 *       因此输出文件里不可能残留拍摄设备、GPS 坐标等隐私字段；</li>
 *   <li>把带 alpha 的 PNG/WebP 统一压到不透明白底，避免透明区在 JPEG 里变成黑块。</li>
 * </ul>
 *
 * <p><b>已知取舍</b>：剥离 EXIF 意味着同时丢弃 {@code Orientation} 标记，手机竖拍照片不会再被浏览器
 * 自动旋转。若后续要保证竖拍方向正确，需引入 EXIF 解析库先按 {@code Orientation} 旋转再重绘。
 *
 * <p><b>已知限制</b>：JDK 17 内置 {@code ImageIO} 不含 WebP 解码器。{@code webp} 仍按契约放行到魔数校验，
 * 但真实 WebP 文件会在解码阶段以 {@code IMAGE_EXCEEDED} 明确拒绝（而不是静默存成坏图）；
 * 如需真正支持 WebP，须额外引入 WebP 的 ImageIO SPI 实现。
 */
public final class ImageUtil {

    /** 主图目标宽度（等比，不放大）。 */
    public static final int MAIN_WIDTH = 1200;
    /** 缩略图目标宽度（等比，不放大）。 */
    public static final int THUMB_WIDTH = 300;
    /** 缩略图文件名后缀：{@code xxx.jpg → xxx_thumb.jpg}。 */
    public static final String THUMB_SUFFIX = "_thumb";
    /** 统一输出 JPEG 质量。 */
    private static final float OUTPUT_QUALITY = 0.85F;

    /** 允许的扩展名白名单（小写）。 */
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp");

    /** 魔数判定所需的最短字节数：WEBP 需要读到第 12 字节。 */
    private static final int MIN_MAGIC_BYTES = 12;

    private ImageUtil() {
    }

    /**
     * 由真实文件头识别图片格式；无法识别时返回 {@code null}（绝不抛异常，便于布尔判定）。
     */
    public enum Magic {
        JPEG, PNG, WEBP
    }

    /**
     * 取扩展名并校验白名单；无扩展名或非白名单一律 {@code IMAGE_EXCEEDED}。
     *
     * @return 小写扩展名（不含点）
     */
    public static String extractSafeExt(String originalFilename) {
        if (originalFilename == null || !originalFilename.contains(".")) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "图片文件名不合法");
        }
        String ext = originalFilename.substring(originalFilename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "仅支持 jpg/jpeg/png/webp 格式图片");
        }
        return ext;
    }

    /**
     * 读取文件头魔数判定真实格式；字节不足或不是已知图片头时返回 {@code null}。
     *
     * <p>支持：JPEG（{@code FF D8 FF}）、PNG（{@code 89 50 4E 47 0D 0A 1A 0A}）、
     * WebP（{@code RIFF....WEBP}）。
     */
    public static Magic detectMagic(byte[] bytes) {
        if (bytes == null || bytes.length < MIN_MAGIC_BYTES) {
            return null;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return Magic.JPEG;
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return Magic.PNG;
        }
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return Magic.WEBP;
        }
        return null;
    }

    /**
     * 是否为受支持的图片文件头（不抛异常的布尔形态，供单测与轻量预检使用）。
     */
    public static boolean verifyMagic(byte[] bytes) {
        return detectMagic(bytes) != null;
    }

    /**
     * 扩展名 + 魔数<b>一致性</b>强校验：拦截改名假图片与「内容/后缀错配」的伪装文件。
     *
     * @throws BizException {@code IMAGE_EXCEEDED}（HTTP 400）
     */
    public static void verifyMagic(String originalFilename, byte[] bytes) {
        String ext = extractSafeExt(originalFilename);
        Magic magic = detectMagic(bytes);
        if (magic == null) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "图片文件内容不是有效的 jpg/jpeg/png/webp 文件");
        }
        if (!accepts(magic, ext)) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED,
                    "图片实际内容为 " + magic.name().toLowerCase(Locale.ROOT) + "，与扩展名 ." + ext + " 不一致");
        }
    }

    /** 魔数与扩展名是否属于同一格式族（jpg 与 jpeg 互通）。 */
    private static boolean accepts(Magic magic, String ext) {
        return switch (magic) {
            case JPEG -> "jpg".equals(ext) || "jpeg".equals(ext);
            case PNG -> "png".equals(ext);
            case WEBP -> "webp".equals(ext);
        };
    }

    /**
     * 等比压缩为 JPEG 并写入目标路径：目标宽度取 {@code min(原图宽, targetWidth)}，<b>绝不放大</b>。
     *
     * <p>父目录不存在时自动 {@code mkdirs}；输出不含任何 EXIF/GPS/ICC 元数据（见类注释）。
     *
     * @param rawBytes    已通过魔数校验的原图字节
     * @param targetWidth 目标宽度（主图 1200 / 缩略图 300）
     * @param targetPath  目标文件绝对路径
     * @throws BizException {@code IMAGE_EXCEEDED}：损坏图片或写入失败
     */
    public static void compressToJpg(byte[] rawBytes, int targetWidth, Path targetPath) {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "图片内容为空");
        }
        if (targetWidth <= 0) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "目标宽度不合法");
        }
        try {
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(rawBytes));
            if (decoded == null) {
                // 含 JDK 无解码器的 WebP：明确报错，绝不落一张坏图
                throw new BizException(ErrorCode.IMAGE_EXCEEDED,
                        "无法解码该图片（当前运行环境不支持此图片编码）");
            }
            BufferedImage opaque = toOpaqueRgb(decoded);
            int width = Math.min(opaque.getWidth(), targetWidth);
            Thumbnails.of(opaque)
                    .width(width)
                    .outputFormat("jpg")
                    .outputQuality(OUTPUT_QUALITY)
                    .toFile(targetPath.toFile());
        } catch (BizException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "图片压缩存储失败");
        }
    }

    /**
     * 重绘到全新的不透明白底 {@code TYPE_INT_RGB} 位图：剥离全部元数据并消除 alpha。
     */
    private static BufferedImage toOpaqueRgb(BufferedImage src) {
        BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, src.getWidth(), src.getHeight());
            graphics.drawImage(src, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return rgb;
    }
}
