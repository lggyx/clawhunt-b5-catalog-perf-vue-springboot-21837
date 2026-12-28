package com.qingning.catalog.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 性能预算配置（application.yml 中 app.performance.*）。
 * 后端分页上限、缓存 TTL/容量均由此驱动；前端常量见 frontend/src/performance.js。
 */
@Component
@ConfigurationProperties(prefix = "app.performance")
public class PerformanceProperties {

    private int searchDebounceMs = 300;
    private int defaultPageSize = 20;
    private int maxPageSize = 50;
    private int cacheTtlSeconds = 60;
    private int cacheMaxSize = 1000;
    private int maxSqlPerSearch = 4;
    private int maxSqlPerDetail = 2;
    private double cacheHitRateTarget = 0.80;

    public int getSearchDebounceMs() {
        return searchDebounceMs;
    }

    public void setSearchDebounceMs(int searchDebounceMs) {
        this.searchDebounceMs = searchDebounceMs;
    }

    public int getDefaultPageSize() {
        return defaultPageSize;
    }

    public void setDefaultPageSize(int defaultPageSize) {
        this.defaultPageSize = defaultPageSize;
    }

    public int getMaxPageSize() {
        return maxPageSize;
    }

    public void setMaxPageSize(int maxPageSize) {
        this.maxPageSize = maxPageSize;
    }

    public int getCacheTtlSeconds() {
        return cacheTtlSeconds;
    }

    public void setCacheTtlSeconds(int cacheTtlSeconds) {
        this.cacheTtlSeconds = cacheTtlSeconds;
    }

    public int getCacheMaxSize() {
        return cacheMaxSize;
    }

    public void setCacheMaxSize(int cacheMaxSize) {
        this.cacheMaxSize = cacheMaxSize;
    }

    public int getMaxSqlPerSearch() {
        return maxSqlPerSearch;
    }

    public void setMaxSqlPerSearch(int maxSqlPerSearch) {
        this.maxSqlPerSearch = maxSqlPerSearch;
    }

    public int getMaxSqlPerDetail() {
        return maxSqlPerDetail;
    }

    public void setMaxSqlPerDetail(int maxSqlPerDetail) {
        this.maxSqlPerDetail = maxSqlPerDetail;
    }

    public double getCacheHitRateTarget() {
        return cacheHitRateTarget;
    }

    public void setCacheHitRateTarget(double cacheHitRateTarget) {
        this.cacheHitRateTarget = cacheHitRateTarget;
    }
}
