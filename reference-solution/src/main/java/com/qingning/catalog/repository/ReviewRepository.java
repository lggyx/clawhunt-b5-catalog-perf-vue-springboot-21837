package com.qingning.catalog.repository;

import com.qingning.catalog.domain.Review;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * 评价数据访问。
 * - 详情页只取最近 5 条（LIMIT 由方法名 Top5 生成）；
 * - 列表页用 aggregateByProductIds 一次 IN + GROUP BY 聚合整页评价数与均分，替代逐商品 count 查询（N+1）。
 */
public interface ReviewRepository extends JpaRepository<Review, String> {

    List<Review> findTop5ByProductIdOrderByCreatedAtDesc(String productId);

    @Query("""
            select r.productId, count(r), avg(r.score)
            from Review r
            where r.productId in :ids
            group by r.productId
            """)
    List<Object[]> aggregateByProductIds(@Param("ids") Collection<String> ids);
}
