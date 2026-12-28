package com.qingning.catalog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

/**
 * 青柠优选商品目录服务（性能优化参考解）。
 * 开启声明式缓存：列表搜索、商品详情、聚合统计均走 Caffeine 本地缓存，TTL 与容量见 app.performance。
 */
@SpringBootApplication
@EnableCaching
public class CatalogApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatalogApplication.class, args);
    }
}
