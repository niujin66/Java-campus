package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 item_image
 */
public class ItemImage {

    private Long id;

    private Long itemId;

    private String imgUrl;

    private Integer sortNo;

    private LocalDateTime createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public String getImgUrl() {
        return imgUrl;
    }

    public void setImgUrl(String imgUrl) {
        this.imgUrl = imgUrl;
    }

    public Integer getSortNo() {
        return sortNo;
    }

    public void setSortNo(Integer sortNo) {
        this.sortNo = sortNo;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    @Override
    public String toString() {
        return "ItemImage{" +
                "id=" + id + ", " +
                "itemId=" + itemId + ", " +
                "imgUrl=" + imgUrl + ", " +
                "sortNo=" + sortNo + ", " +
                "createTime=" + createTime +
                "};";
    }
}
