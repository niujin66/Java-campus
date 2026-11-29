package com.csu.loop.vo;

import java.util.Collections;
import java.util.List;

/**
 * 对齐《概要设计 V1.5》第四章统一分页返回格式
 */
public class PageResult<T> {

    private List<T> list;
    private long total;
    private int pages;
    private int page;
    private int pageSize;

    public PageResult() {
    }

    public PageResult(List<T> list, long total, int pages, int page, int pageSize) {
        this.list = list == null ? Collections.emptyList() : list;
        this.total = total;
        this.pages = pages;
        this.page = page;
        this.pageSize = pageSize;
    }

    public List<T> getList() {
        return list;
    }

    public void setList(List<T> list) {
        this.list = list;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

    public int getPages() {
        return pages;
    }

    public void setPages(int pages) {
        this.pages = pages;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }
}
