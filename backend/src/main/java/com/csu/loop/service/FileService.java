package com.csu.loop.service;

import com.csu.loop.dto.ItemManifestDTO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 图片上传与本地暂存公共组件（跨模块复用）。
 *
 * <h2>职责边界</h2>
 * <ul>
 *   <li><b>合法性</b>：单张 ≤ 2MB；扩展名白名单（jpg/jpeg/png/webp）与文件头魔数<b>双重</b>校验，
 *       拦截改名假图片与内容/后缀错配的伪装文件；</li>
 *   <li><b>缩放存储</b>：Thumbnailator 去 EXIF 后等比压缩主图至宽
 *       {@link com.csu.loop.util.ImageUtil#MAIN_WIDTH}px，同目录再生成宽
 *       {@link com.csu.loop.util.ImageUtil#THUMB_WIDTH}px 的 {@code _thumb} 缩略图；</li>
 *   <li><b>批量切片</b>：按 {@link ItemManifestDTO} 逐件把扁平的 {@code files[]} 切成各件图片集合，
 *       避免「第 2 件挂上第 1 件的图」这类错位缺陷。</li>
 * </ul>
 *
 * <h2>事务红线（调用方必读）</h2>
 * <p>本组件只写磁盘、<b>不参与数据库事务</b>，因此事务回滚<b>不会</b>自动回收已落盘的图片。
 * 调用方必须把「落库」放进 {@code @Transactional} 方法、把清理放在<b>能感知失败的外层</b>
 * {@code catch} 里调 {@link #deleteQuietly(List)}；详见 {@code ItemService#publish} 的写法。
 * 清理写在事务方法内部是无效的——回滚发生时那段代码根本不会被执行。
 */
public interface FileService {

    /**
     * 校验并暂存一批图片，返回<b>各件物品</b>的图片相对路径集合。
     *
     * <p>调用前调用方应已完成业务校验（件数、配额、价格等）；本方法只负责文件侧校验与落盘。
     * 任一张失败时，本批次<b>已写入磁盘</b>的主图与缩略图会被立即清理，不留孤儿文件。
     *
     * @param manifest 逐件图片张数清单，件数须与 {@code files} 的切片总数一致
     * @param files    扁平的上传文件，按 {@code manifest} 的行顺序切片
     * @return 与 {@code manifest} 逐件对应的图片相对路径，元素形如
     *         {@code /upload/item/yyyyMM/{uuid}.jpg}，可直接拼到站点根路径访问
     * @throws com.csu.loop.exception.BizException {@code IMAGE_EXCEEDED}(2001, HTTP 400)
     */
    List<List<String>> saveBatchImages(ItemManifestDTO manifest, List<MultipartFile> files);

    /**
     * 静默清理上传目录中的图片：对每个主图相对路径同时删除其 {@code _thumb} 缩略图。
     *
     * <p>刻意不抛异常——清理发生在业务异常路径上，任何清理失败只能记日志，
     * 绝不能覆盖掉真正的业务错误码。非 {@code /upload/} 前缀与解析后越出上传根目录的路径一律忽略。
     *
     * @param paths 图片相对路径集合（{@code /upload/item/...jpg}），可为 {@code null}
     */
    void deleteQuietly(List<String> paths);
}
