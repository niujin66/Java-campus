package com.csu.loop.controller;

import com.csu.loop.dto.ItemSearchQuery;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.service.ItemQueryService;
import com.csu.loop.util.Result;
import com.csu.loop.vo.CategoryTreeVO;
import com.csu.loop.vo.ItemSearchResultVO;
import com.csu.loop.vo.ItemSummaryVO;
import com.csu.loop.vo.PageResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 「物品检索与筛选」模块公开接口（B27、B28、X03）。
 *
 * <p>Controller 只负责参数绑定与 {@link Result} 包装，不注入任何 Mapper；
 * 过滤、分页、排序、缓存降级全部由 {@link ItemQueryService} 完成。
 */
@RestController
@RequestMapping("/api/item")
public class ItemQueryController {

    private final ItemQueryService itemQueryService;

    public ItemQueryController(ItemQueryService itemQueryService) {
        this.itemQueryService = itemQueryService;
    }

    /**
     * B27 单件多条件检索。
     *
     * <p>{@code page/pageSize/sort} 的归一化与白名单校验在 Service 内完成：
     * 默认每页 12、上限 100；非法 sort 返回 1001。
     */
    @GetMapping("/search")
    public Result<ItemSearchResultVO> search(ItemSearchQuery query) {
        return Result.ok(itemQueryService.search(query));
    }

    /** B28 两级分类树：只返回 is_show=1 的节点。 */
    @GetMapping("/categories")
    public Result<List<CategoryTreeVO>> categories() {
        return Result.ok(itemQueryService.categories());
    }

    /** X03 在售热门物品：优先取 hot:item:{campus} 并回库复核，Redis 不可用时回源 MySQL。 */
    @GetMapping("/hot")
    public Result<PageResult<ItemSummaryVO>> hot(
            @RequestParam(value = "campus", required = false) String campus,
            PageQuery pageQuery) {
        return Result.ok(itemQueryService.hot(campus, pageQuery));
    }
}
