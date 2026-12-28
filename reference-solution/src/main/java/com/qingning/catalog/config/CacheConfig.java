package com.qingning.catalog.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Caffeine 本地缓存配置：
 * - 固定缓存名（与 CacheNames 一致），避免运行时动态建缓存绕过预算；
 * - expireAfterWrite 60s 控制数据新鲜度（TTL）；
 * - maximumSize 1000 控制堆内存上限；
 * - recordStats 暴露命中率，供 /api/cache/stats 观测。
 */
@Configuration
public class CacheConfig {

    @Bean
    public CacheManager cacheManager(PerformanceProperties properties) {
        CaffeineCacheManager manager = new CaffeineCacheManager(
                CacheNames.PRODUCT_DETAIL, CacheNames.PRODUCT_SEARCH, CacheNames.PRODUCT_STATS);
        manager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(properties.getCacheTtlSeconds()))
                .maximumSize(properties.getCacheMaxSize())
                .recordStats());
        return manager;
    }
}
