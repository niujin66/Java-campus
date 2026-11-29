package com.csu.loop.util;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;

import java.util.Map;

/**
 * 物品检索动态排序白名单映射（附带 id 二级排序键确保稳定分页，杜绝 ORDER BY 注入）
 */
public final class SortWhitelist {

    private SortWhitelist() {
    }

    private static final Map<String, String> ITEM_SORT_MAP = Map.of(
            "latest", "i.create_time DESC, i.id DESC",
            "hot", "i.view_count DESC, i.id DESC",
            "price_asc", "i.price ASC, i.id ASC"
    );

    public static String resolveItemSort(String sortKey) {
        if (sortKey == null || sortKey.isBlank()) {
            return ITEM_SORT_MAP.get("latest");
        }
        String mapped = ITEM_SORT_MAP.get(sortKey.trim());
        if (mapped == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "不支持的排序方式: " + sortKey);
        }
        return mapped;
    }
}
