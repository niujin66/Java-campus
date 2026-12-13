package com.csu.loop.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 通用批量图片上传的「清单视图」：只承载<b>每件物品各占几张图</b>。
 *
 * <p>由 {@link ItemPublishRequest} 的逐行 {@code imageCount} 投影而来（{@link #fromRows(List)}），
 * 供 {@code com.csu.loop.service.FileService#saveBatchImages} 把扁平的 {@code files[]}
 * 按件切片，避免「第 2 件挂上第 1 件的图」这类错位缺陷。
 *
 * <p>刻意<b>不可变</b>：切片依据一旦确定，暂存过程中不允许被改写；同时允许元素为 {@code null}
 * （不做 {@code List.copyOf} 的 null 检查），让空 {@code imageCount} 由调用方与文件服务
 * 统一报 {@code IMAGE_EXCEEDED}，而不是在这里抛 {@code NullPointerException} 泄漏成 500。
 */
public final class ItemManifestDTO {

    private final List<Integer> imageCounts;

    public ItemManifestDTO(List<Integer> imageCounts) {
        Objects.requireNonNull(imageCounts, "imageCounts 不能为 null");
        this.imageCounts = Collections.unmodifiableList(new ArrayList<>(imageCounts));
    }

    /**
     * 由 B03 manifest 的逐行明细投影出各件图片张数；{@code rows} 为 null 时返回空清单。
     */
    public static ItemManifestDTO fromRows(List<ItemManifestRow> rows) {
        if (rows == null) {
            return new ItemManifestDTO(List.of());
        }
        List<Integer> counts = new ArrayList<>(rows.size());
        for (ItemManifestRow row : rows) {
            counts.add(row == null ? null : row.getImageCount());
        }
        return new ItemManifestDTO(counts);
    }

    /** 各件物品的图片张数，顺序与 {@code files[]} 的切片顺序一致。 */
    public List<Integer> getImageCounts() {
        return imageCounts;
    }

    /** 物品件数。 */
    public int itemCount() {
        return imageCounts.size();
    }

    /** 声明上传的图片总数；含 {@code null} 时按 0 计。 */
    public int totalImages() {
        int total = 0;
        for (Integer count : imageCounts) {
            if (count != null && count > 0) {
                total += count;
            }
        }
        return total;
    }

    @Override
    public String toString() {
        return "ItemManifestDTO{items=" + imageCounts.size() + ", imageCounts=" + imageCounts + "};";
    }
}
