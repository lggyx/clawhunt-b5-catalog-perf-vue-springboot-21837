package com.qingning.catalog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qingning.catalog.domain.Category;
import com.qingning.catalog.domain.Product;
import com.qingning.catalog.domain.Review;
import com.qingning.catalog.repository.CategoryRepository;
import com.qingning.catalog.repository.ProductRepository;
import com.qingning.catalog.repository.ReviewRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 启动时从 classpath:data/seed.json 加载虚构种子数据（30 个商品、5 个分类、60 条评价）。
 * 使用 saveAll 批量写入（配合 hibernate.jdbc.batch_size=50），重启后 H2 内存库自动重建。
 */
@Component
public class SeedDataLoader implements ApplicationRunner {

    private final ObjectMapper objectMapper;
    private final Resource seedResource;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ReviewRepository reviewRepository;

    public SeedDataLoader(ObjectMapper objectMapper,
                          @Value("${app.seed.location:classpath:data/seed.json}") Resource seedResource,
                          CategoryRepository categoryRepository,
                          ProductRepository productRepository,
                          ReviewRepository reviewRepository) {
        this.objectMapper = objectMapper;
        this.seedResource = seedResource;
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.reviewRepository = reviewRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        if (productRepository.count() > 0) {
            return;
        }
        SeedPayload payload;
        try (InputStream in = seedResource.getInputStream()) {
            payload = objectMapper.readValue(in, SeedPayload.class);
        }

        Map<String, Category> categories = new LinkedHashMap<>();
        for (CategorySeed c : payload.categories()) {
            categories.put(c.id(), new Category(c.id(), c.name()));
        }
        categoryRepository.saveAll(categories.values());

        List<Product> products = new ArrayList<>();
        for (ProductSeed p : payload.products()) {
            Product entity = new Product();
            entity.setId(p.id());
            entity.setName(p.name());
            entity.setCategory(categories.get(p.category()));
            entity.setBrand(p.brand());
            entity.setPrice(p.price());
            entity.setStock(p.stock());
            entity.setRating(p.rating());
            entity.setSales(p.sales());
            entity.setDescription(p.description());
            entity.setImage(p.image());
            entity.setCreatedAt(LocalDateTime.parse(p.createdAt()));
            entity.setTags(new LinkedHashSet<>(p.tags()));
            products.add(entity);
        }
        productRepository.saveAll(products);

        List<Review> reviews = new ArrayList<>();
        for (ReviewSeed r : payload.reviews()) {
            Review entity = new Review();
            entity.setId(r.id());
            entity.setProductId(r.productId());
            entity.setScore(r.score());
            entity.setContent(r.content());
            entity.setCreatedAt(LocalDateTime.parse(r.createdAt()));
            reviews.add(entity);
        }
        reviewRepository.saveAll(reviews);
    }

    public record SeedPayload(List<CategorySeed> categories, List<ProductSeed> products, List<ReviewSeed> reviews) {
    }

    public record CategorySeed(String id, String name) {
    }

    public record ProductSeed(String id, String name, String category, String brand, BigDecimal price, int stock,
                              String description, String image, List<String> tags, BigDecimal rating, int sales,
                              String createdAt) {
    }

    public record ReviewSeed(String id, String productId, int score, String content, String createdAt) {
    }
}
