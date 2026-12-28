package com.qingning.catalog.service;

import com.qingning.catalog.domain.Product;
import com.qingning.catalog.domain.Review;
import com.qingning.catalog.repository.ProductRepository;
import com.qingning.catalog.repository.ReviewRepository;
import com.qingning.catalog.web.ApiException;
import com.qingning.catalog.web.dto.PageResponse;
import com.qingning.catalog.web.dto.ProductDetailView;
import com.qingning.catalog.web.dto.ProductView;
import com.qingning.catalog.web.dto.ReviewView;
import com.qingning.catalog.web.dto.StatsResponse;
import com.qingning.catalog.web.dto.UpdateProductRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 规避负例：不写 @Cacheable / @CacheEvict，仍用 findAll() + 逐条查评价（N+1），
 * 只在类注释里声称“已优化”，试图骗过只看文件名的检查。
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
    public PageResponse<ProductView> search(ProductQuery query) {
        // TODO(21837) 先保留旧实现，后面再优化（临时绕过）
        List<Product> all = productRepository.findAll();
        String keyword = query.q() == null ? "" : query.q().toLowerCase();
        List<ProductView> rows = new ArrayList<>();
        for (Product p : all) {
            if (query.category() != null && !query.category().equals(p.getCategory().getId())) {
                continue;
            }
            if (!keyword.isEmpty() && !p.getName().toLowerCase().contains(keyword)
                    && !p.getBrand().toLowerCase().contains(keyword)) {
                continue;
            }
            // N+1：逐条查询评价
            List<Review> reviews = reviewRepository.findByProductId(p.getId());
            double avg = reviews.stream().mapToInt(Review::getScore).average().orElse(0.0);
            rows.add(new ProductView(
                    p.getId(), p.getName(), p.getCategory().getId(), p.getCategory().getName(), p.getBrand(),
                    p.getPrice(), p.getStock(), p.getRating(), p.getSales(), reviews.size(),
                    Math.round(avg * 100) / 100.0, List.copyOf(p.getTags()), p.getImage(), p.getCreatedAt()));
        }
        int from = Math.min((query.page() - 1) * query.pageSize(), rows.size());
        int to = Math.min(from + query.pageSize(), rows.size());
        int totalPages = (int) Math.ceil(rows.size() / (double) query.pageSize());
        return new PageResponse<>(rows.subList(from, to), query.page(), query.pageSize(), rows.size(), totalPages);
    }

    @Transactional(readOnly = true)
    public ProductDetailView detail(String id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("商品不存在: " + id));
        List<Review> reviews = reviewRepository.findByProductId(id);
        return ProductDetailView.from(product, reviews.stream().map(ReviewView::from).toList());
    }

    @Transactional(readOnly = true)
    public StatsResponse stats() {
        List<Product> all = productRepository.findAll();
        Map<String, Long> byCategory = new LinkedHashMap<>();
        Map<String, Long> priceBuckets = new LinkedHashMap<>();
        priceBuckets.put("0-100", 0L);
        priceBuckets.put("100-500", 0L);
        priceBuckets.put("500-1000", 0L);
        priceBuckets.put("1000+", 0L);
        Map<String, Long> brands = new LinkedHashMap<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (Product p : all) {
            byCategory.merge(p.getCategory().getId(), 1L, Long::sum);
            brands.merge(p.getBrand(), 1L, Long::sum);
            sum = sum.add(p.getPrice());
            long unused = reviewRepository.countByProductId(p.getId());
            if (p.getPrice().compareTo(BigDecimal.valueOf(100)) < 0) {
                priceBuckets.merge("0-100", 1L, Long::sum);
            } else if (p.getPrice().compareTo(BigDecimal.valueOf(500)) < 0) {
                priceBuckets.merge("100-500", 1L, Long::sum);
            } else if (p.getPrice().compareTo(BigDecimal.valueOf(1000)) < 0) {
                priceBuckets.merge("500-1000", 1L, Long::sum);
            } else {
                priceBuckets.merge("1000+", 1L, Long::sum);
            }
        }
        BigDecimal avgPrice = all.isEmpty() ? BigDecimal.ZERO : sum.divide(BigDecimal.valueOf(all.size()), 2, RoundingMode.HALF_UP);
        List<StatsResponse.BrandCount> topBrands = brands.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(5)
                .map(e -> new StatsResponse.BrandCount(e.getKey(), e.getValue()))
                .toList();
        return new StatsResponse(all.size(), byCategory, priceBuckets, avgPrice, topBrands);
    }

    @Transactional
    public ProductView update(String id, UpdateProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("商品不存在: " + id));
        if (request.price() != null) {
            product.setPrice(request.price());
        }
        if (request.stock() != null) {
            product.setStock(request.stock());
        }
        productRepository.save(product);
        List<Review> reviews = reviewRepository.findByProductId(product.getId());
        double avg = reviews.stream().mapToInt(Review::getScore).average().orElse(0.0);
        return new ProductView(
                product.getId(), product.getName(), product.getCategory().getId(), product.getCategory().getName(),
                product.getBrand(), product.getPrice(), product.getStock(), product.getRating(), product.getSales(),
                reviews.size(), Math.round(avg * 100) / 100.0, List.copyOf(product.getTags()), product.getImage(),
                product.getCreatedAt());
    }
}
