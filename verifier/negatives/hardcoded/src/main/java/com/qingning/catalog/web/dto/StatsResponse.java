package com.qingning.catalog.web.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 聚合统计响应：{total, byCategory, priceBuckets, avgPrice, topBrands}。
 */
public record StatsResponse(long total, Map<String, Long> byCategory, Map<String, Long> priceBuckets,
                            BigDecimal avgPrice, List<BrandCount> topBrands) {

    public record BrandCount(String brand, long count) {
    }
}
