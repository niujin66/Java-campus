package com.csu.loop.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * B03 {@code POST /api/item/publish} 的 manifest 入参（multipart 中以 JSON 字符串提交）。
 *
 * <p>分层：整批 <b>共用</b> 的交接信息（校区 / 面交地点 / 可交接时段）在本类；
 * 逐件不同的字段在 {@link ItemManifestRow}。
 *
 * <p>{@code batchKey} 非空且已落库时，本次请求按幂等处理：直接返回既有 itemIds，
 * 不重复落库（唯一键 {@code uk_item_batch_pos(batch_key, batch_pos)}）。
 */
public class ItemPublishRequest {

    /** 批次标识（UUID 字符串，最长 36）；单件发布留空。 */
    private String batchKey;
    /** 整批共用校区。 */
    private String campus;
    /** 整批共用建议面交地点。 */
    private String tradePlace;
    /** 整批共用最早可交接时刻。 */
    private LocalDateTime pickupFrom;
    /** 整批共用最晚可交接时刻。 */
    private LocalDateTime pickupUntil;
    /** 逐件明细，长度必须为 1（单件）或 2～10（批量）。 */
    private List<ItemManifestRow> items;

    public String getBatchKey() {
        return batchKey;
    }

    public void setBatchKey(String batchKey) {
        this.batchKey = batchKey;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }

    public String getTradePlace() {
        return tradePlace;
    }

    public void setTradePlace(String tradePlace) {
        this.tradePlace = tradePlace;
    }

    public LocalDateTime getPickupFrom() {
        return pickupFrom;
    }

    public void setPickupFrom(LocalDateTime pickupFrom) {
        this.pickupFrom = pickupFrom;
    }

    public LocalDateTime getPickupUntil() {
        return pickupUntil;
    }

    public void setPickupUntil(LocalDateTime pickupUntil) {
        this.pickupUntil = pickupUntil;
    }

    public List<ItemManifestRow> getItems() {
        return items;
    }

    public void setItems(List<ItemManifestRow> items) {
        this.items = items;
    }

    @Override
    public String toString() {
        return "ItemPublishRequest{" +
                "batchKey=" + batchKey + ", " +
                "campus=" + campus + ", " +
                "tradePlace=" + tradePlace + ", " +
                "pickupFrom=" + pickupFrom + ", " +
                "pickupUntil=" + pickupUntil + ", " +
                "rows=" + (items == null ? 0 : items.size()) +
                "};";
    }
}
