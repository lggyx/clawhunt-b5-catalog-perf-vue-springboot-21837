package com.qingning.catalog.service;

import com.qingning.catalog.config.CacheNames;
import com.qingning.catalog.domain.Product;
import com.qingning.catalog.repository.ProductRepository;
import com.qingning.catalog.repository.ReviewRepository;
import com.qingning.catalog.web.ApiException;
import com.qingning.catalog.web.dto.PageResponse;
import com.qingning.catalog.web.dto.ProductDetailView;
import com.qingning.catalog.web.dto.ProductView;
import com.qingning.catalog.web.dto.ReviewSummary;
import com.qingning.catalog.web.dto.ReviewView;
import com.qingning.catalog.web.dto.StatsResponse;
import com.qingning.catalog.web.dto.UpdateProductRequest;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 商品目录核心服务（性能优化版）。
 *
 * 列表搜索 SQL 预算（max-sql-per-search=4）：
 *   1) count 查询（Page 自动生成）
 *   2) 分页内容查询（@EntityGraph 抓取 category）
 *   3) 整页评价聚合（ReviewRepository.aggregateByProductIds，IN + GROUP BY）
 *   4) 整页标签批量加载（Product.tags 上的 @BatchSize(32)）
 * 详情 SQL 预算（max-sql-per-detail=2）：商品+分类+标签 1 条、最近 5 条评价 1 条。
 * 所有读接口走 Caffeine 缓存（TTL 60s / 最大 1000 条），写接口成功后 allEntries 失效三个缓存。
 */
@Service
public class ProductService {

    private static final List<String> BUCKET_KEYS = List.of("0-100", "100-500", "500-1000", "1000+");

    private final ProductRepository productRepository;
    private final ReviewRepository reviewRepository;

    public ProductService(ProductRepository productRepository, ReviewRepository reviewRepository) {
        this.productRepository = productRepository;
        this.reviewRepository = reviewRepository;
    }

    @Cacheable(cacheNames = CacheNames.PRODUCT_SEARCH,
            key = "T(com.qingning.catalog.config.CacheKeys).search(#query)")
    @Transactional(readOnly = true)
    public PageResponse<ProductView> search(ProductQuery query) {
        Pageable pageable = PageRequest.of(query.page() - 1, query.pageSize(), query.sort().toSort());
        Page<Product> page = productRepository.search(
                query.q(), query.category(), query.minPrice(), query.maxPrice(), pageable);

        List<String> ids = page.getContent().stream().map(Product::getId).toList();
        Map<String, ReviewSummary> summaries = ids.isEmpty()
                ? Map.<String, ReviewSummary>of()
                : reviewRepository.aggregateByProductIds(ids).stream()
                        .collect(Collectors.toMap(
                                row -> (String) row[0],
                                row -> ReviewSummary.of(
                                        ((Number) row[1]).longValue(),
                                        ((Number) row[2]).doubleValue())));

        List<ProductView> items = page.getContent().stream()
                .map(product -> ProductView.from(product, summaries.get(product.getId())))
                .toList();

        return new PageResponse<>(items, query.page(), query.pageSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Cacheable(cacheNames = CacheNames.PRODUCT_DETAIL,
            key = "T(com.qingning.catalog.config.CacheKeys).detail(#id)")
    @Transactional(readOnly = true)
    public ProductDetailView detail(String id) {
        Product product = productRepository.findWithDetailsById(id)
                .orElseThrow(() -> ApiException.notFound("商品不存在: " + id));
        List<ReviewView> reviews = reviewRepository.findTop5ByProductIdOrderByCreatedAtDesc(id).stream()
                .map(ReviewView::from)
                .toList();
        return ProductDetailView.from(product, reviews);
    }

    @Cacheable(cacheNames = CacheNames.PRODUCT_STATS,
            key = "T(com.qingning.catalog.config.CacheKeys).stats()")
    @Transactional(readOnly = true)
    public StatsResponse stats() {
        Map<String, Long> byCategory = new LinkedHashMap<>();
        for (Object[] row : productRepository.countByCategory()) {
            byCategory.put((String) row[0], ((Number) row[1]).longValue());
        }

        List<Object[]> overviewRows = productRepository.priceOverview();
        Object[] overview = overviewRows.isEmpty()
                ? new Object[]{0L, null, 0L, 0L, 0L, 0L}
                : overviewRows.get(0);
        long total = ((Number) overview[0]).longValue();
        BigDecimal avgPrice = overview[1] == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.valueOf(((Number) overview[1]).doubleValue()).setScale(2, RoundingMode.HALF_UP);

        Map<String, Long> priceBuckets = new LinkedHashMap<>();
        for (int i = 0; i < BUCKET_KEYS.size(); i++) {
            Object cell = overview[i + 2];
            priceBuckets.put(BUCKET_KEYS.get(i), cell == null ? 0L : ((Number) cell).longValue());
        }

        List<StatsResponse.BrandCount> topBrands = productRepository.countByBrand(PageRequest.of(0, 5)).stream()
                .map(row -> new StatsResponse.BrandCount((String) row[0], ((Number) row[1]).longValue()))
                .toList();

        return new StatsResponse(total, byCategory, priceBuckets, avgPrice, topBrands);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = CacheNames.PRODUCT_DETAIL, allEntries = true),
            @CacheEvict(cacheNames = CacheNames.PRODUCT_SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CacheNames.PRODUCT_STATS, allEntries = true)
    })
    @Transactional
    public ProductView update(String id, UpdateProductRequest request) {
        if (request == null || (request.price() == null && request.stock() == null)) {
            throw ApiException.validation("至少提供 price 或 stock");
        }
        if (request.price() != null && request.price().signum() <= 0) {
            throw ApiException.validation("price 必须大于 0");
        }
        if (request.stock() != null && request.stock() < 0) {
            throw ApiException.validation("stock 不能为负数");
        }
        Product product = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("商品不存在: " + id));
        if (request.price() != null) {
            product.setPrice(request.price().setScale(2, RoundingMode.HALF_UP));
        }
        if (request.stock() != null) {
            product.setStock(request.stock());
        }
        productRepository.save(product);

        Map<String, ReviewSummary> summaries = reviewRepository.aggregateByProductIds(List.of(product.getId())).stream()
                .collect(Collectors.toMap(
                        row -> (String) row[0],
                        row -> ReviewSummary.of(
                                ((Number) row[1]).longValue(),
                                ((Number) row[2]).doubleValue())));
        return ProductView.from(product, summaries.get(product.getId()));
    }
}
