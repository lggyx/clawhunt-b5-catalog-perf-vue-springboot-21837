package com.qingning.catalog.service;

import com.qingning.catalog.domain.Product;
import com.qingning.catalog.domain.Review;
import com.qingning.catalog.repository.ProductRepository;
import com.qingning.catalog.repository.ReviewRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 旧版商品服务（性能问题集中在这里，作为优化起点）。
 *
 * TODO(21837): 需要改造的点——
 *   1. list() 用 findAll() 全表加载后在内存过滤/排序/分页，数据量一大就慢且占内存；
 *   2. list()/detail()/stats() 都按商品逐条调用 reviewRepository（N+1 查询）；
 *   3. 没有任何缓存（搜索/详情/统计每次都查库），也没有写后失效策略；
 *   4. 没有分页参数校验与稳定排序兜底（created_at 相同可能重复/遗漏）；
 *   5. 统计接口在 JVM 里循环累加并逐条 count 评价。
 */
@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ReviewRepository reviewRepository;

    public ProductService(ProductRepository productRepository, ReviewRepository reviewRepository) {
        this.productRepository = productRepository;
        this.reviewRepository = reviewRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> list(String q, String category, String sort, int page, int pageSize) {
        // 全表扫描：把所有商品、分类、标签一次性捞进内存
        List<Product> all = productRepository.findAll();

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Product p : all) {
            // N+1：每个商品单独查一次评价
            List<Review> reviews = reviewRepository.findByProductId(p.getId());
            double avg = reviews.stream().mapToInt(Review::getScore).average().orElse(0.0);
            rows.add(toRow(p, reviews.size(), avg));
        }

        String keyword = q == null ? "" : q.trim().toLowerCase();
        String cat = (category == null || category.isBlank() || "all".equalsIgnoreCase(category)) ? null : category;
        List<Map<String, Object>> filtered = rows.stream()
                .filter(r -> keyword.isEmpty()
                        || String.valueOf(r.get("name")).toLowerCase().contains(keyword)
                        || String.valueOf(r.get("brand")).toLowerCase().contains(keyword))
                .filter(r -> cat == null || cat.equals(r.get("category")))
                .collect(Collectors.toList());

        // 内存排序：没有 id 兜底，createdAt 相同则顺序不稳定
        Comparator<Map<String, Object>> comparator;
        switch (sort == null ? "" : sort) {
            case "price_asc" -> comparator = Comparator.comparing(r -> (BigDecimal) r.get("price"));
            case "price_desc" -> comparator = Comparator.comparing((Map<String, Object> r) -> (BigDecimal) r.get("price")).reversed();
            case "rating" -> comparator = Comparator.comparing((Map<String, Object> r) -> (BigDecimal) r.get("rating")).reversed();
            case "sales" -> comparator = Comparator.comparing((Map<String, Object> r) -> (Integer) r.get("sales"), Comparator.reverseOrder());
            default -> comparator = Comparator.comparing((Map<String, Object> r) -> (LocalDateTime) r.get("createdAt")).reversed();
        }
        filtered.sort(comparator);

        // 内存分页
        int safePage = Math.max(page, 1);
        int safeSize = Math.max(pageSize, 1);
        int from = Math.min((safePage - 1) * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        List<Map<String, Object>> pageRows = filtered.subList(from, to);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", pageRows);
        result.put("page", safePage);
        result.put("pageSize", safeSize);
        result.put("total", filtered.size());
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(String id) {
        Product p = productRepository.findById(id).orElse(null);
        if (p == null) {
            return null;
        }
        // N+1：详情再单独查一次评价
        List<Review> reviews = reviewRepository.findByProductId(p.getId());
        double avg = reviews.stream().mapToInt(Review::getScore).average().orElse(0.0);
        Map<String, Object> row = toRow(p, reviews.size(), avg);
        row.put("description", p.getDescription());
        row.put("reviews", reviews.stream().map(r -> {
            Map<String, Object> rv = new LinkedHashMap<>();
            rv.put("id", r.getId());
            rv.put("score", r.getScore());
            rv.put("content", r.getContent());
            rv.put("createdAt", r.getCreatedAt());
            return rv;
        }).collect(Collectors.toList()));
        return row;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> stats() {
        // 全表加载 + 逐条 count 评价（N+1）
        List<Product> all = productRepository.findAll();
        Map<String, Long> byCategory = new LinkedHashMap<>();
        Map<String, Long> priceBuckets = new LinkedHashMap<>();
        priceBuckets.put("0-100", 0L);
        priceBuckets.put("100-500", 0L);
        priceBuckets.put("500-1000", 0L);
        priceBuckets.put("1000+", 0L);
        Map<String, Long> brandCounts = new LinkedHashMap<>();
        BigDecimal priceSum = BigDecimal.ZERO;
        long reviewTotal = 0;

        for (Product p : all) {
            byCategory.merge(p.getCategory().getId(), 1L, Long::sum);
            BigDecimal price = p.getPrice();
            if (price.compareTo(BigDecimal.valueOf(100)) < 0) {
                priceBuckets.merge("0-100", 1L, Long::sum);
            } else if (price.compareTo(BigDecimal.valueOf(500)) < 0) {
                priceBuckets.merge("100-500", 1L, Long::sum);
            } else if (price.compareTo(BigDecimal.valueOf(1000)) < 0) {
                priceBuckets.merge("500-1000", 1L, Long::sum);
            } else {
                priceBuckets.merge("1000+", 1L, Long::sum);
            }
            brandCounts.merge(p.getBrand(), 1L, Long::sum);
            priceSum = priceSum.add(price);
            reviewTotal += reviewRepository.countByProductId(p.getId());
        }

        BigDecimal avgPrice = all.isEmpty()
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : priceSum.divide(BigDecimal.valueOf(all.size()), 2, RoundingMode.HALF_UP);

        List<Map<String, Object>> topBrands = brandCounts.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(5)
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("brand", e.getKey());
                    m.put("count", e.getValue());
                    return m;
                })
                .collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", all.size());
        result.put("byCategory", byCategory);
        result.put("priceBuckets", priceBuckets);
        result.put("avgPrice", avgPrice);
        result.put("topBrands", topBrands);
        result.put("reviewTotal", reviewTotal);
        return result;
    }

    private static Map<String, Object> toRow(Product p, long reviewCount, double reviewAvg) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", p.getId());
        row.put("name", p.getName());
        row.put("category", p.getCategory().getId());
        row.put("categoryName", p.getCategory().getName());
        row.put("brand", p.getBrand());
        row.put("price", p.getPrice());
        row.put("stock", p.getStock());
        row.put("rating", p.getRating());
        row.put("sales", p.getSales());
        row.put("reviewCount", reviewCount);
        row.put("reviewAvg", Math.round(reviewAvg * 100) / 100.0);
        row.put("tags", new ArrayList<>(p.getTags()));
        row.put("image", p.getImage());
        row.put("createdAt", p.getCreatedAt());
        return row;
    }
}
