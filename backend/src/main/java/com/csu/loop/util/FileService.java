package com.csu.loop.util;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 图片上传、双尺寸缩放存储与事务异常暂存文件回滚清理服务
 */
@Service
public class FileService {

    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private static final long MAX_IMAGE_BYTES = 2L * 1024 * 1024;
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    @Value("${app.upload-root:D:/data/campus-loop/upload}")
    private String uploadRoot;

    /**
     * 校验并保存一批图片（单张 ≤ 2MB、魔数校验、主图 1200px + 缩略图 300px）。
     * 若中间任一张失败，立即清理本批次已写入磁盘的文件。
     */
    public List<String> saveBatchImages(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "请至少上传 1 张实拍图片");
        }
        List<String> relativePaths = new ArrayList<>();
        String monthDir = LocalDateTime.now(DateUtil.ZONE_SHANGHAI).format(MONTH_FMT);
        Path rootDir = Paths.get(uploadRoot).toAbsolutePath().normalize();

        try {
            for (MultipartFile file : files) {
                if (file == null || file.isEmpty() || file.getSize() > MAX_IMAGE_BYTES) {
                    throw new BizException(ErrorCode.IMAGE_EXCEEDED, "单张图片不能为空且不得超过 2MB");
                }
                ImageUtil.extractSafeExt(file.getOriginalFilename());
                byte[] bytes = file.getBytes();
                if (!ImageUtil.verifyMagic(bytes)) {
                    throw new BizException(ErrorCode.IMAGE_EXCEEDED, "图片文件内容格式不合法");
                }

                String fileId = IdUtil.verifyToken();
                String mainRel = "item/" + monthDir + "/" + fileId + ".jpg";
                String thumbRel = "item/" + monthDir + "/" + fileId + "_thumb.jpg";

                ImageUtil.compressToJpg(bytes, 1200, rootDir.resolve(mainRel));
                ImageUtil.compressToJpg(bytes, 300, rootDir.resolve(thumbRel));
                relativePaths.add("/upload/" + mainRel);
            }
            return relativePaths;
        } catch (BizException ex) {
            deleteQuietly(relativePaths);
            throw ex;
        } catch (IOException ex) {
            deleteQuietly(relativePaths);
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "读取上传图片失败");
        }
    }

    /**
     * 事务失败或删除物品时静默清理主图及缩略图
     */
    public void deleteQuietly(List<String> relativeUrls) {
        if (relativeUrls == null || relativeUrls.isEmpty()) {
            return;
        }
        Path rootDir = Paths.get(uploadRoot).toAbsolutePath().normalize();
        for (String url : relativeUrls) {
            if (url == null || !url.startsWith("/upload/")) {
                continue;
            }
            String rel = url.substring("/upload/".length());
            deleteOne(rootDir.resolve(rel));
            if (rel.endsWith(".jpg")) {
                String thumbRel = rel.substring(0, rel.length() - 4) + "_thumb.jpg";
                deleteOne(rootDir.resolve(thumbRel));
            }
        }
    }

    private void deleteOne(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (IOException ex) {
            log.warn("Failed to cleanup temp image {}: {}", p, ex.getMessage());
        }
    }
}
