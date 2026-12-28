package com.qingning.catalog.web.dto;

import com.qingning.catalog.domain.Product;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record ProductDetailView(String id, String name, String category, String categoryName, String brand,
                                BigDecimal price, int stock, BigDecimal rating, int sales,
                                String description, String image, List<String> tags, LocalDateTime createdAt,
                                List<ReviewView> reviews) {

    public static ProductDetailView from(Product product, List<ReviewView> reviews) {
        return new ProductDetailView(
                product.getId(),
                product.getName(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getBrand(),
                product.getPrice(),
                product.getStock(),
                product.getRating(),
                product.getSales(),
                product.getDescription(),
                product.getImage(),
                List.copyOf(product.getTags()),
                product.getCreatedAt(),
                reviews);
    }
}
