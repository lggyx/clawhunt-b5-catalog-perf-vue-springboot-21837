package com.qingning.catalog.repository;

import com.qingning.catalog.domain.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * 商品数据访问。
 * 性能约定：
 * - 列表查询在数据库完成过滤/排序/分页（Page + 显式 countQuery），不再 findAll 后内存分页；
 * - 列表内容只 join fetch to-one 的 category，集合 tags 由 @BatchSize 批量加载，避免集合 join 造成内存分页；
 * - 统计全部走数据库聚合（GROUP BY / 条件 SUM），不把全表捞进 JVM。
 */
public interface ProductRepository extends JpaRepository<Product, String> {

    @EntityGraph(attributePaths = {"category"})
    @Query(value = """
            select p from Product p
            where (:category is null or p.category.id = :category)
              and (:q is null or lower(p.name) like lower(concat('%', :q, '%'))
                   or lower(p.brand) like lower(concat('%', :q, '%')))
              and (:minPrice is null or p.price >= :minPrice)
              and (:maxPrice is null or p.price <= :maxPrice)
            """,
            countQuery = """
            select count(p) from Product p
            where (:category is null or p.category.id = :category)
              and (:q is null or lower(p.name) like lower(concat('%', :q, '%'))
                   or lower(p.brand) like lower(concat('%', :q, '%')))
              and (:minPrice is null or p.price >= :minPrice)
              and (:maxPrice is null or p.price <= :maxPrice)
            """)
    Page<Product> search(@Param("q") String q,
                         @Param("category") String category,
                         @Param("minPrice") BigDecimal minPrice,
                         @Param("maxPrice") BigDecimal maxPrice,
                         Pageable pageable);

    @EntityGraph(attributePaths = {"category", "tags"})
    @Query("select distinct p from Product p where p.id = :id")
    Optional<Product> findWithDetailsById(@Param("id") String id);

    @Query("select p.category.id, count(p) from Product p group by p.category.id")
    List<Object[]> countByCategory();

    @Query("""
            select count(p), avg(p.price),
                   sum(case when p.price < 100 then 1 else 0 end),
                   sum(case when p.price >= 100 and p.price < 500 then 1 else 0 end),
                   sum(case when p.price >= 500 and p.price < 1000 then 1 else 0 end),
                   sum(case when p.price >= 1000 then 1 else 0 end)
            from Product p
            """)
    List<Object[]> priceOverview();

    @Query("select p.brand, count(p) from Product p group by p.brand order by count(p) desc, p.brand asc")
    List<Object[]> countByBrand(Pageable pageable);
}
