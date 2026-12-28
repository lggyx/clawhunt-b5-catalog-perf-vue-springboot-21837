# 参考解：青柠优选商品目录（Vue 3 + Spring Boot 性能优化）

本目录是「商品目录页与搜索接口性能优化」的完整参考解：后端为 Spring Boot 3.3 + Spring Data JPA + Caffeine 本地缓存，前端为 Vue 3 + Vite。

## 目录结构

```
reference-solution/
├── pom.xml                                   # Spring Boot 3.3.5 / Java 17 / web + data-jpa + cache + caffeine + validation + h2
├── src/main/java/com/qingning/catalog/
│   ├── CatalogApplication.java               # @SpringBootApplication + @EnableCaching
│   ├── config/
│   │   ├── CacheNames.java                   # productDetail / productSearch / productStats
│   │   ├── CacheKeys.java                    # 搜索 key 覆盖 q/category/minPrice/maxPrice/page/pageSize/sort
│   │   ├── CacheConfig.java                  # CaffeineCacheManager：TTL 60s / 最大 1000 / recordStats
│   │   └── PerformanceProperties.java        # 绑定 app.performance.*
│   ├── domain/{Category,Product,Review}.java # Product：category LAZY、tags @BatchSize(32)、@Table 索引声明
│   ├── repository/
│   │   ├── ProductRepository.java            # 分页 search（@Query + countQuery）、findWithDetailsById、3 条聚合查询
│   │   ├── ReviewRepository.java             # 详情 Top5、列表 IN + GROUP BY 批量聚合
│   │   └── CategoryRepository.java
│   ├── service/
│   │   ├── ProductService.java               # @Cacheable × 3、@Caching evict × 3、批量查询编排
│   │   ├── ProductQuery.java                 # 参数解析与校验（422 INVALID_PARAMS）、稳定排序
│   │   └── SeedDataLoader.java               # 启动加载 data/seed.json（30 商品 / 60 评价）
│   └── web/
│       ├── ProductController.java            # /api/health、/api/products、/api/products/{id}、/api/products/stats、PATCH
│       ├── CacheStatsController.java         # /api/cache/stats（Caffeine CacheStats 命中率观测）
│       ├── ApiException.java / ApiExceptionHandler.java  # 统一错误体 {error:{code,message}}
│       └── dto/*.java                        # PageResponse、ProductView、ProductDetailView、StatsResponse 等
├── src/main/resources/
│   ├── application.yml                       # 性能预算 app.performance.*、H2、JPA 批量参数、open-in-view=false
│   ├── schema.sql                            # 建表 + 复合索引 idx_products_category_created_id 等
│   └── data/seed.json                        # 纯虚构种子数据
└── frontend/
    ├── package.json / vite.config.js / index.html
    └── src/
        ├── performance.js                    # 前端性能预算常量（300ms / 20 / overscan 4 / 200px / 20）
        ├── api.js                            # fetch + AbortSignal 透传 + 统一错误解析
        ├── App.vue                           # 首屏 2 请求、防抖搜索、虚拟滚动、加载更多、刷新失效
        ├── composables/useDebouncedRef.js    # 300ms 防抖 + onScopeDispose 清理
        ├── composables/useVirtualList.js     # 定高行虚拟滚动 + rAF 合并 scroll
        ├── composables/usePageCache.js       # 分页 LRU 缓存（容量 20）
        └── components/{ProductCard,LazyImage}.vue  # IntersectionObserver 图片懒加载（rootMargin 200px）
```

## 性能预算（与 task.md / application.yml 一致）

| 指标 | 预算值 | 落地位置 |
|---|---|---|
| 搜索防抖延迟 search-debounce-ms | 300 ms | `application.yml` + `frontend/src/performance.js` + `useDebouncedRef.js` |
| 默认每页条数 default-page-size | 20 | `application.yml` + `PerformanceProperties` + `ProductQuery.parse` |
| 每页上限 max-page-size | 50 | `application.yml` + `ProductQuery.parse`（超限 422） |
| 缓存 TTL cache-ttl-seconds | 60 s | `application.yml` + `CacheConfig`（Caffeine `expireAfterWrite`） |
| 缓存容量 cache-max-size | 1000 | `application.yml` + `CacheConfig`（Caffeine `maximumSize`） |
| 搜索 SQL 次数上限 max-sql-per-search | 4 | count + 分页内容 + 评价批量聚合 + 标签批量加载 |
| 详情 SQL 次数上限 max-sql-per-detail | 2 | 商品/分类/标签 1 条 + 最近 5 条评价 1 条 |
| 缓存命中率目标 cache-hit-rate-target | 0.80 | `/api/cache/stats` 暴露 Caffeine `hitRate` |
| 首屏请求数 | ≤ 2 | `App.vue` onMounted 并发 `fetchProducts` + `fetchStats` |
| 虚拟滚动 overscan | 4 行 | `useVirtualList.js`（仅渲染可视区 + 上下 4 行） |
| 图片懒加载 rootMargin | 200 px | `LazyImage.vue`（IntersectionObserver） |
| 分页缓存容量 PAGE_CACHE_LIMIT | 20 页 | `usePageCache.js`（Map LRU 淘汰） |

## 优化前后对照

| 问题（初始 workspace） | 优化（参考解） |
|---|---|
| `productRepository.findAll()` 全表加载后在 JVM 过滤/排序/分页 | `ProductRepository.search` 在数据库完成过滤、排序、分页（`Page` + 显式 `countQuery`） |
| 每个商品调用一次 `reviewRepository.findByProductId`（N+1） | `ReviewRepository.aggregateByProductIds`：一页商品一次 `IN + GROUP BY` 批量聚合 |
| 每个商品单独加载 tags（EAGER + N+1） | `@BatchSize(32)` 批量加载整页标签，配合 `open-in-view=false` |
| 无缓存，重复请求重复查库 | `@Cacheable` × 3（详情/搜索/统计），Caffeine TTL 60s、最大 1000 条、`recordStats` |
| 写操作后数据陈旧或全量失效缺失 | `@Caching(evict = ...)` 对三个缓存 `allEntries = true` 失效 |
| schema 无索引，分类+排序走全表扫描 | 复合索引 `idx_products_category_created_id(category_id, created_at DESC, id DESC)` + 价格/品牌/评价索引 |
| 排序无兜底，分页边界可能重复/遗漏 | 所有排序追加 `id` 作为最终排序键 |
| 前端每次输入即请求、无取消、全量渲染、图片全量加载 | 300ms 防抖、AbortController 取消旧请求、虚拟滚动、IntersectionObserver 懒加载、分页 LRU 缓存 |
| 首屏分别请求商品/分类/品牌/统计 | 首屏仅 2 个请求（列表 + stats），分类与品牌从 stats 读取 |

## 真实启动（有 JDK 17+ 与 Maven 3.9+ 的环境）

```bash
# 后端：H2 内存库，启动自动执行 schema.sql 并加载 data/seed.json
mvn spring-boot:run
# 或：mvn -q package -DskipTests && java -jar target/b5-catalog-perf-1.0.0.jar

# 前端（另开终端）
cd frontend
npm install
npm run dev            # http://localhost:5173，/api 代理到 http://localhost:8080
```

接口冒烟：

```bash
curl "http://localhost:8080/api/health"
curl "http://localhost:8080/api/products?category=digital&page=1&pageSize=20&sort=newest"
curl "http://localhost:8080/api/products/P-1001"
curl "http://localhost:8080/api/products/stats"
curl "http://localhost:8080/api/cache/stats"
curl -X PATCH "http://localhost:8080/api/products/P-1001" -H "Content-Type: application/json" -d "{\"price\": 379.00}"
```

压测建议（真实环境验证预算）：

```bash
# 同一搜索连续请求 20 次，观察第二次起 /api/cache/stats 中 productSearch.hitRate 明显上升
for i in $(seq 1 20); do curl -s "http://localhost:8080/api/products?category=digital&page=1" > /dev/null; done
curl -s "http://localhost:8080/api/cache/stats"
```

## 离线契约自检（无需 Maven / JDK / 数据库）

本交付在无 Maven 的机器上提供纯 Node 的确定性验收脚本，直接读取源码与种子数据做契约断言：

```bash
# 在交付包根目录执行
node verifier/run.mjs                                             # 参考解：全部 PASS，exit 0
node verifier/run.mjs --target workspace --label workspace        # 初始 workspace：大量失败，exit 1
node verifier/run.mjs --target verifier/negatives/hardcoded --label hardcoded  # 规避负例：大量失败，exit 1
```

离线自检覆盖：种子数据自洽、pom 依赖、性能预算配置、缓存注解与失效、批量查询替代 N+1、分页与索引、懒加载、前端防抖/虚拟滚动/图片懒加载/请求取消/分页缓存、首屏请求数、统一错误体与反规避标记。

## 说明与边界

- 种子数据为纯虚构演示数据（30 个商品、5 个分类、60 条评价、8 个虚构品牌），不含真实生产数据、凭证或隐私。
- 默认使用 H2 内存库以便零依赖复现；生产切换 MySQL/PostgreSQL 时只需替换数据源并把 `schema.sql` 中的 `CREATE INDEX` 迁移到对应迁移脚本，JPA 查询与缓存层不变。
- 本地缓存适合单实例目录读多写少场景；多实例部署时应把 Caffeine 换成 Redis 并保留同样的 key 维度与失效策略。
