package com.qingning.catalog.repository;

import com.qingning.catalog.domain.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 规避负例：没有数据库分页查询，也没有聚合统计，仍然把数据全部捞进内存。
 */
public interface ProductRepository extends JpaRepository<Product, String> {

    List<Product> findByCategoryId(String categoryId);

    List<Product> findByNameContainingIgnoreCase(String name);
}
