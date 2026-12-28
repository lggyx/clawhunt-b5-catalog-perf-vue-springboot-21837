package com.qingning.catalog.service;

import com.qingning.catalog.config.PerformanceProperties;
import com.qingning.catalog.web.ApiException;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.Set;

/**
 * 已校验的商品查询条件。解析失败统一抛 422 INVALID_PARAMS。
 */
public record ProductQuery(String q, String category, BigDecimal minPrice, BigDecimal maxPrice,
                           int page, int pageSize, SortOption sort) {

    public static final Set<String> ALLOWED_CATEGORIES = Set.of("digital", "home", "outdoor", "beauty", "food");

    public enum SortOption {
        NEWEST("newest"),
        PRICE_ASC("price_asc"),
        PRICE_DESC("price_desc"),
        RATING("rating"),
        SALES("sales");

        private final String code;

        SortOption(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }

        public static SortOption from(String raw) {
            if (raw == null || raw.isBlank()) {
                return NEWEST;
            }
            for (SortOption option : values()) {
                if (option.code.equalsIgnoreCase(raw.trim())) {
                    return option;
                }
            }
            throw ApiException.invalidParams("sort 非法: " + raw);
        }

        /** 所有排序都追加 id 作为最终排序键，保证分页边界稳定、不重不漏。 */
        public Sort toSort() {
            return switch (this) {
                case PRICE_ASC -> Sort.by(Sort.Order.asc("price"), Sort.Order.asc("id"));
                case PRICE_DESC -> Sort.by(Sort.Order.desc("price"), Sort.Order.desc("id"));
                case RATING -> Sort.by(Sort.Order.desc("rating"), Sort.Order.desc("id"));
                case SALES -> Sort.by(Sort.Order.desc("sales"), Sort.Order.desc("id"));
                case NEWEST -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
            };
        }
    }

    public static ProductQuery parse(String q, String category, String minPrice, String maxPrice,
                                     String page, String pageSize, String sort,
                                     PerformanceProperties properties) {
        String keyword = q == null ? null : q.trim();
        if (keyword != null && keyword.isEmpty()) {
            keyword = null;
        }
        if (keyword != null && keyword.length() > 50) {
            throw ApiException.invalidParams("q 最长 50 个字符");
        }

        String cat = category == null ? null : category.trim();
        if (cat != null && (cat.isEmpty() || "all".equalsIgnoreCase(cat))) {
            cat = null;
        }
        if (cat != null && !ALLOWED_CATEGORIES.contains(cat)) {
            throw ApiException.invalidParams("category 非法: " + cat);
        }

        BigDecimal min = parsePrice(minPrice, "minPrice");
        BigDecimal max = parsePrice(maxPrice, "maxPrice");
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw ApiException.invalidParams("minPrice 不能大于 maxPrice");
        }

        int p = parseInt(page, 1, "page");
        if (p < 1) {
            throw ApiException.invalidParams("page 必须 ≥ 1");
        }

        int ps = parseInt(pageSize, properties.getDefaultPageSize(), "pageSize");
        if (ps < 1 || ps > properties.getMaxPageSize()) {
            throw ApiException.invalidParams("pageSize 必须在 1–" + properties.getMaxPageSize() + " 之间");
        }

        return new ProductQuery(keyword, cat, min, max, p, ps, SortOption.from(sort));
    }

    private static int parseInt(String raw, int defaultValue, String name) {
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw ApiException.invalidParams(name + " 必须为整数");
        }
    }

    private static BigDecimal parsePrice(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(raw.trim());
            if (value.signum() < 0) {
                throw ApiException.invalidParams(name + " 不能为负数");
            }
            return value;
        } catch (NumberFormatException e) {
            throw ApiException.invalidParams(name + " 必须为数字");
        }
    }
}
