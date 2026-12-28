package com.qingning.catalog.repository;

import com.qingning.catalog.domain.Product;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * TODO(21837): 目前只有 JpaRepository 默认方法，列表查询使用 findAll() 全表加载后在内存过滤/排序/分页。
 *              需要新增数据库分页查询（Page + @Query + countQuery）、索引与批量抓取。
 */
public interface ProductRepository extends JpaRepository<Product, String> {
}
