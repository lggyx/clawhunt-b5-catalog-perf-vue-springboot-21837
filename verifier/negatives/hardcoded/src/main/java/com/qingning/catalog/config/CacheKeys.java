package com.qingning.catalog.config;

import com.qingning.catalog.service.ProductQuery;

/**
 * 规避负例：搜索缓存 key 只取关键词，忽略分类/价格/页码/页大小/排序，
 * 不同条件会互相串缓存（第 1 页与第 2 页返回同一份数据）。
 */
public final class CacheKeys {

    private CacheKeys() {
    }

    public static String search(ProductQuery query) {
        return "q=" + (query.q() == null ? "" : query.q());
    }

    public static String detail(String id) {
        return "id=" + id;
    }

    public static String stats() {
        return "all";
    }
}
