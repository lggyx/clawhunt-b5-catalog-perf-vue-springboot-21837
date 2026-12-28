package com.qingning.catalog.config;

import com.qingning.catalog.service.ProductQuery;

import java.util.Locale;

/**
 * 缓存 key 生成器。
 * 搜索 key 必须覆盖全部查询维度（关键词、分类、价格区间、页码、页大小、排序），
 * 否则不同条件会互相串缓存（例如第 1 页与第 2 页共用 key）。
 */
public final class CacheKeys {

    private CacheKeys() {
    }

    public static String search(ProductQuery query) {
        return String.join("|",
                "q=" + (query.q() == null ? "" : query.q().toLowerCase(Locale.ROOT)),
                "category=" + (query.category() == null ? "all" : query.category()),
                "minPrice=" + (query.minPrice() == null ? "" : query.minPrice().stripTrailingZeros().toPlainString()),
                "maxPrice=" + (query.maxPrice() == null ? "" : query.maxPrice().stripTrailingZeros().toPlainString()),
                "page=" + query.page(),
                "pageSize=" + query.pageSize(),
                "sort=" + query.sort().code());
    }

    public static String detail(String id) {
        return "id=" + id;
    }

    public static String stats() {
        return "all";
    }
}
