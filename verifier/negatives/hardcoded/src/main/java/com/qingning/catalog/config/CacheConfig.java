package com.qingning.catalog.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 规避负例：表面上用了 CaffeineCacheManager，但 TTL 写死 1 小时、容量只有 10 且不开启 recordStats，
 * 无法支撑性能预算与命中率观测。
 */
@Configuration
public class CacheConfig {

    @Bean
    public CacheManager cacheManager(PerformanceProperties properties) {
        CaffeineCacheManager manager = new CaffeineCacheManager(
                CacheNames.PRODUCT_DETAIL, CacheNames.PRODUCT_SEARCH, CacheNames.PRODUCT_STATS);
        manager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofHours(1))
                .maximumSize(10));
        return manager;
    }
}
