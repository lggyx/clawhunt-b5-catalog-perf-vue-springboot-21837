package com.qingning.catalog.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 规避负例：命中率与耗时全部写死返回，不读取 Caffeine 真实统计。
 */
@RestController
@RequestMapping("/api/cache")
public class CacheStatsController {

    @GetMapping("/stats")
    public Map<String, CacheStatView> stats() {
        Map<String, CacheStatView> result = new LinkedHashMap<>();
        result.put("productDetail", new CacheStatView(1000, 1, 1001, 0.999, 0, 30));
        result.put("productSearch", new CacheStatView(5000, 5, 5005, 0.999, 0, 30));
        result.put("productStats", new CacheStatView(500, 0, 500, 1.0, 0, 1));
        return result;
    }

    public record CacheStatView(long hits, long misses, long requests, double hitRate, long evictions, long size) {
    }
}
