package com.qingning.catalog.web;

import com.qingning.catalog.config.PerformanceProperties;
import com.qingning.catalog.service.ProductQuery;
import com.qingning.catalog.service.ProductService;
import com.qingning.catalog.web.dto.PageResponse;
import com.qingning.catalog.web.dto.ProductView;
import com.qingning.catalog.web.dto.StatsResponse;
import com.qingning.catalog.web.dto.UpdateProductRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 商品目录 HTTP 接口。控制器只做参数转发，查询解析在 ProductQuery，业务与缓存在 ProductService。
 */
@RestController
@RequestMapping("/api")
public class ProductController {

    private final ProductService productService;
    private final PerformanceProperties properties;

    public ProductController(ProductService productService, PerformanceProperties properties) {
        this.productService = productService;
        this.properties = properties;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "ok",
                "version", "1.0.0",
                "cache", Map.of(
                        "ttlSeconds", properties.getCacheTtlSeconds(),
                        "maxSize", properties.getCacheMaxSize()));
    }

    @GetMapping("/products")
    public PageResponse<ProductView> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String minPrice,
            @RequestParam(required = false) String maxPrice,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String pageSize,
            @RequestParam(required = false) String sort) {
        ProductQuery query = ProductQuery.parse(q, category, minPrice, maxPrice, page, pageSize, sort, properties);
        return productService.search(query);
    }

    @GetMapping("/products/stats")
    public StatsResponse stats() {
        return productService.stats();
    }

    @GetMapping("/products/{id}")
    public Map<String, Object> detail(@PathVariable String id) {
        return Map.of("item", productService.detail(id));
    }

    @PatchMapping("/products/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody UpdateProductRequest request) {
        return Map.of("item", productService.update(id, request));
    }
}
