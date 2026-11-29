package com.csu.loop.entity;

/**
 * 对应数据表 category
 */
public class Category {

    private Long id;

    private String categoryName;

    private Long parentId;

    private Integer sortNo;

    private Integer isShow;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public Integer getSortNo() {
        return sortNo;
    }

    public void setSortNo(Integer sortNo) {
        this.sortNo = sortNo;
    }

    public Integer getIsShow() {
        return isShow;
    }

    public void setIsShow(Integer isShow) {
        this.isShow = isShow;
    }

    @Override
    public String toString() {
        return "Category{" +
                "id=" + id + ", " +
                "categoryName=" + categoryName + ", " +
                "parentId=" + parentId + ", " +
                "sortNo=" + sortNo + ", " +
                "isShow=" + isShow +
                "};";
    }
}
