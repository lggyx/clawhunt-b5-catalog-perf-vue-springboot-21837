package com.qingning.catalog.repository;

import com.qingning.catalog.domain.Review;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReviewRepository extends JpaRepository<Review, String> {

    // TODO(21837): 逐商品调用会形成 N+1，需要改为 IN + GROUP BY 的批量聚合查询。
    List<Review> findByProductId(String productId);

    long countByProductId(String productId);
}
