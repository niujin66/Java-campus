package com.csu.loop.vo;

import java.util.ArrayList;
import java.util.List;

/**
 * B28 分类树出参（只暴露 id / name / children 两级，不序列化 Category Entity）。
 */
public class CategoryTreeVO {

    private Long id;
    private String name;
    /** 二级节点此处为空数组；初始化保证 JSON 中 children 永远是数组。 */
    private List<CategoryTreeVO> children = new ArrayList<>();

    public CategoryTreeVO() {
    }

    public CategoryTreeVO(Long id, String name) {
        this.id = id;
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<CategoryTreeVO> getChildren() {
        return children;
    }

    public void setChildren(List<CategoryTreeVO> children) {
        this.children = children;
    }
}
