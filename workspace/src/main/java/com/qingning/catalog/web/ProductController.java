package com.qingning.catalog.web;

import com.qingning.catalog.service.ProductService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 旧版商品目录接口（无参数校验、无缓存、无更新接口）。
 * TODO(21837): 按 task.md 契约补齐参数校验（422 INVALID_PARAMS）、统一错误体、PATCH 更新与缓存失效。
 */
@RestController
@RequestMapping("/api")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "ok", "version", "1.0.0");
    }

    @GetMapping("/products")
    public Map<String, Object> list(
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "20") int pageSize,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String sort) {
        return productService.list(q, category, sort, page, pageSize);
    }

    @GetMapping("/products/stats")
    public Map<String, Object> stats() {
        return productService.stats();
    }

    @GetMapping("/products/{id}")
    public ResponseEntity<Map<String, Object>> detail(@PathVariable String id) {
        Map<String, Object> item = productService.detail(id);
        if (item == null) {
            // 旧版错误格式不统一：直接返回字符串
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "product not found"));
        }
        return ResponseEntity.ok(Map.of("item", item));
    }
}
