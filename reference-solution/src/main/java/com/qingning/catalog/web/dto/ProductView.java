package com.qingning.catalog.web.dto;

import com.qingning.catalog.domain.Product;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 列表视图：不返回 description，降低首屏 JSON 体积。
 */
public record ProductView(String id, String name, String category, String categoryName, String brand,
                          BigDecimal price, int stock, BigDecimal rating, int sales,
                          long reviewCount, double reviewAvg, List<String> tags, String image,
                          LocalDateTime createdAt) {

    public static ProductView from(Product product, ReviewSummary summary) {
        return new ProductView(
                product.getId(),
                product.getName(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getBrand(),
                product.getPrice(),
                product.getStock(),
                product.getRating(),
                product.getSales(),
                summary == null ? 0L : summary.count(),
                summary == null ? 0.0 : summary.avg(),
                List.copyOf(product.getTags()),
                product.getImage(),
                product.getCreatedAt());
    }
}
