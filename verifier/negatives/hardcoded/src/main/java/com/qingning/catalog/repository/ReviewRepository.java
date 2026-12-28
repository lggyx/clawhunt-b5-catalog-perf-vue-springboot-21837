package com.qingning.catalog.repository;

import com.qingning.catalog.domain.Review;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 规避负例：仍按商品逐条查询（N+1），没有批量聚合。
 */
public interface ReviewRepository extends JpaRepository<Review, String> {

    List<Review> findByProductId(String productId);

    long countByProductId(String productId);
}
