package com.qingning.catalog.config;

/**
 * 缓存名称常量。注解中统一引用这里，避免字符串散落导致失效遗漏。
 */
public final class CacheNames {

    /** 商品详情（按 id） */
    public static final String PRODUCT_DETAIL = "productDetail";
    /** 商品搜索/列表（按查询条件签名 + 分页） */
    public static final String PRODUCT_SEARCH = "productSearch";
    /** 目录聚合统计 */
    public static final String PRODUCT_STATS = "productStats";

    private CacheNames() {
    }
}
