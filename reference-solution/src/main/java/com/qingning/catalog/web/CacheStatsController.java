package com.qingning.catalog.web;

import com.github.benmanes.caffeine.cache.stats.CacheStats;
import com.qingning.catalog.config.CacheNames;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 缓存观测接口：暴露三个 Caffeine 缓存的 hits/misses/hitRate/evictions/size，
 * 用于验证命中率预算（cache-hit-rate-target=0.80）。
 */
@RestController
@RequestMapping("/api/cache")
public class CacheStatsController {

    private final CacheManager cacheManager;

    public CacheStatsController(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @GetMapping("/stats")
    public Map<String, CacheStatView> stats() {
        Map<String, CacheStatView> result = new LinkedHashMap<>();
        for (String name : List.of(CacheNames.PRODUCT_DETAIL, CacheNames.PRODUCT_SEARCH, CacheNames.PRODUCT_STATS)) {
            Cache cache = cacheManager.getCache(name);
            if (cache == null) {
                continue;
            }
            Object nativeCache = cache.getNativeCache();
            if (nativeCache instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> caffeine) {
                CacheStats stats = caffeine.stats();
                result.put(name, new CacheStatView(
                        stats.hitCount(),
                        stats.missCount(),
                        stats.requestCount(),
                        Math.round(stats.hitRate() * 10000) / 10000.0,
                        stats.evictionCount(),
                        cache.estimatedSize()));
            }
        }
        return result;
    }

    public record CacheStatView(long hits, long misses, long requests, double hitRate, long evictions, long size) {
    }
}
