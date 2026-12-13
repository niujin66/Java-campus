package com.csu.loop.service.impl;

import com.csu.loop.dto.ItemManifestDTO;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.FileService;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.IdUtil;
import com.csu.loop.util.ImageUtil;
import jakarta.annotation.PostConstruct;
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
 * {@link FileService} 的本地磁盘实现：{@code ${app.upload-root}/item/{yyyyMM}/{uuid}.jpg}。
 *
 * <p>存储位置<b>只</b>来自配置项 {@code app.upload-root}，绝不写进 JAR 内部或 {@code src/main/resources}，
 * 也不硬编码相对项目路径；目录不存在时自动 {@code mkdirs}。
 *
 * <p>对外暴露的相对路径固定为 {@code /upload/item/...}，与
 * {@link com.csu.loop.config.WebMvcConfig} 注册的 {@code /upload/**} 静态资源映射一一对应。
 */
@Service
public class FileServiceImpl implements FileService {

    private static final Logger log = LoggerFactory.getLogger(FileServiceImpl.class);

    /** 单张图片体积上限：2MB（与 {@code spring.servlet.multipart.max-file-size} 保持一致）。 */
    private static final long MAX_IMAGE_BYTES = 2L * 1024 * 1024;
    /** 每件物品图片张数下限。 */
    private static final int MIN_ROW_IMAGES = 1;
    /** 每件物品图片张数上限（对齐 B03 契约）。 */
    private static final int MAX_ROW_IMAGES = 5;

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");
    /** 对外 URL 前缀，必须与 WebMvcConfig 的静态资源 handler 一致。 */
    private static final String URL_PREFIX = "/upload/";
    private static final String ITEM_DIR = "item";
    private static final String JPG_SUFFIX = ".jpg";

    /** 规范化后的上传根目录绝对路径，构造时解析一次。 */
    private final Path uploadRoot;

    public FileServiceImpl(@Value("${app.upload-root:D:/data/campus-loop/upload}") String uploadRoot) {
        this.uploadRoot = Paths.get(uploadRoot).toAbsolutePath().normalize();
    }

    /**
     * 启动时确保上传根目录存在；失败只告警不阻断启动——真正的写入仍会再试一次并给出明确错误。
     */
    @PostConstruct
    void prepareUploadRoot() {
        try {
            Files.createDirectories(uploadRoot);
        } catch (IOException ex) {
            log.warn("上传根目录创建失败，上传接口将不可用: root={}, err={}", uploadRoot, ex.getMessage());
        }
    }

    /* ============================ 批量暂存 ============================ */

    @Override
    public List<List<String>> saveBatchImages(ItemManifestDTO manifest, List<MultipartFile> files) {
        List<Integer> counts = requireImageCounts(manifest);
        List<MultipartFile> uploads = files == null ? List.of() : files;

        int declared = 0;
        for (int count : counts) {
            declared += count;
        }
        if (declared != uploads.size()) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED,
                    "各件声明的图片总数（" + declared + "）与上传文件数（" + uploads.size() + "）不一致");
        }

        String monthDir = LocalDateTime.now(DateUtil.ZONE_SHANGHAI).format(MONTH_FMT);
        List<List<String>> stagedByItem = new ArrayList<>(counts.size());
        // 已落盘主图的相对 URL：任一环节失败都按这份清单回滚，保证不留孤儿文件
        List<String> written = new ArrayList<>(declared);

        try {
            int cursor = 0;
            for (int count : counts) {
                List<String> rowPaths = new ArrayList<>(count);
                for (int index = 0; index < count; index++) {
                    rowPaths.add(storeOne(uploads.get(cursor++), monthDir, written));
                }
                stagedByItem.add(rowPaths);
            }
            return stagedByItem;
        } catch (RuntimeException ex) {
            // 本组件不在事务内，失败必须在这里立即回滚已写入的磁盘文件
            deleteQuietly(written);
            throw ex;
        }
    }

    /**
     * 校验并暂存单张图片：体积 → 扩展名 + 魔数一致性 → 主图 1200px → 缩略图 300px。
     *
     * @param written 已落盘主图清单，主图一成功即登记，使缩略图失败时也能被回滚覆盖
     * @return 可直接访问的相对 URL
     */
    private String storeOne(MultipartFile file, String monthDir, List<String> written) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "上传图片不能为空");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "单张图片不得超过 2MB");
        }
        byte[] raw;
        try {
            raw = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "读取上传图片失败");
        }
        // 以真实字节长度复查一次，避免声明体积与实际内容不一致
        if (raw.length > MAX_IMAGE_BYTES) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "单张图片不得超过 2MB");
        }
        // 扩展名白名单 + 文件头魔数一致性：拦截改名的 txt 与后缀错配的伪装文件
        ImageUtil.verifyMagic(file.getOriginalFilename(), raw);

        // 存储名一律用 UUID + .jpg：不含任何用户可控字符，杜绝路径穿越与覆盖
        String fileId = IdUtil.verifyToken();
        String relativeBase = ITEM_DIR + "/" + monthDir + "/" + fileId;
        Path mainPath = uploadRoot.resolve(relativeBase + JPG_SUFFIX);
        Path thumbPath = uploadRoot.resolve(relativeBase + ImageUtil.THUMB_SUFFIX + JPG_SUFFIX);

        ImageUtil.compressToJpg(raw, ImageUtil.MAIN_WIDTH, mainPath);
        String mainUrl = URL_PREFIX + relativeBase + JPG_SUFFIX;
        written.add(mainUrl);
        ImageUtil.compressToJpg(raw, ImageUtil.THUMB_WIDTH, thumbPath);
        return mainUrl;
    }

    /** 取出并校验逐件图片张数；空清单或越界一律 {@code IMAGE_EXCEEDED}。 */
    private static List<Integer> requireImageCounts(ItemManifestDTO manifest) {
        if (manifest == null) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "缺少上传清单");
        }
        List<Integer> counts = manifest.getImageCounts();
        if (counts.isEmpty()) {
            throw new BizException(ErrorCode.IMAGE_EXCEEDED, "请至少上传 1 张实拍图片");
        }
        for (int index = 0; index < counts.size(); index++) {
            Integer count = counts.get(index);
            if (count == null || count < MIN_ROW_IMAGES || count > MAX_ROW_IMAGES) {
                throw new BizException(ErrorCode.IMAGE_EXCEEDED,
                        "第 " + (index + 1) + " 件物品需 " + MIN_ROW_IMAGES + "～" + MAX_ROW_IMAGES + " 张实拍图");
            }
        }
        return counts;
    }

    /* ============================ 失败清理 ============================ */

    @Override
    public void deleteQuietly(List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return;
        }
        for (String url : paths) {
            Path mainPath = resolveUploaded(url);
            if (mainPath == null) {
                continue;
            }
            deleteOne(mainPath);
            // 主图与缩略图同目录同前缀，缩略图由命名约定推导；本身已是缩略图时不再二次推导
            String fileName = mainPath.getFileName().toString();
            if (fileName.endsWith(JPG_SUFFIX)) {
                String base = fileName.substring(0, fileName.length() - JPG_SUFFIX.length());
                if (!base.endsWith(ImageUtil.THUMB_SUFFIX)) {
                    deleteOne(mainPath.resolveSibling(base + ImageUtil.THUMB_SUFFIX + JPG_SUFFIX));
                }
            }
        }
    }

    /**
     * 把 {@code /upload/...} 相对 URL 解析为上传根目录内的绝对路径。
     *
     * <p>非 {@code /upload/} 前缀、空路径，以及规范化后越出上传根目录的路径（{@code ../} 穿越）
     * 一律返回 {@code null} 并告警，确保清理动作不可能删到根目录之外的任何文件。
     */
    private Path resolveUploaded(String url) {
        if (url == null || !url.startsWith(URL_PREFIX)) {
            return null;
        }
        String relative = url.substring(URL_PREFIX.length());
        if (relative.isEmpty()) {
            return null;
        }
        Path resolved = uploadRoot.resolve(relative).normalize();
        if (!resolved.startsWith(uploadRoot)) {
            log.warn("已忽略越出上传根目录的清理请求: {}", url);
            return null;
        }
        return resolved;
    }

    private void deleteOne(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            // 清理失败只记日志：绝不能覆盖掉真正的业务错误码
            log.warn("清理暂存图片失败 {}: {}", path, ex.getMessage());
        }
    }
}
