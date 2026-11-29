package com.csu.loop.util;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import net.coobird.thumbnailator.Thumbnails;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * 图片扩展名 + 文件头魔数双校验及等比压缩工具（主图宽 1200px，缩略图宽 300px）
 */
public final class ImageUtil {

    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp");

    private ImageUtil() {
    }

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
     * 校验真实图片文件头魔数（JPEG / PNG / WEBP）
     */
    public static boolean verifyMagic(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return false;
        }
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return true;
        }
        // WEBP: RIFF....WEBP
        return bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
    }

    public static void compressToJpg(byte[] rawBytes, int targetWidth, Path targetPath) {
        try {
            Files.createDirectories(targetPath.getParent());
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(rawBytes));
            if (src == null) {
                throw new BizException(ErrorCode.IMAGE_EXCEEDED, "无法识别的损坏图片文件");
            }
            int width = Math.min(src.getWidth(), targetWidth);
            Thumbnails.of(src)
                    .width(width)
                    .outputFormat("jpg")
                    .outputQuality(0.85)
                    .toFile(targetPath.toFile());
        } catch (BizException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "图片压缩存储失败");
        }
    }
}
