# 任务说明：商品目录页与搜索接口性能优化（Vue 3 + Spring Boot · B5 出题单 #12824 / 21837）

## 背景与目标

「青柠优选」是一个中小型电商的商品目录站：后端 Spring Boot 提供商品列表/搜索、商品详情与目录聚合统计接口，前端 Vue 3 展示商品目录页。项目最初是「能跑就行」的版本——列表接口把整张商品表加载进内存再过滤/排序/分页，逐条查询评价与标签（N+1），没有任何缓存，数据库没有索引；前端每次输入立即发请求、不取消旧请求、一次性拉全量并全部渲染、图片直接加载。

现在需要在不改变对外 URL 与核心字段语义的前提下，对**后端接口与前端目录页做系统性性能优化**，并把性能预算落成可验收的契约。初始 workspace 是旧版慢实现骨架（可启动、缺陷明确，源码中以 `TODO(21837)` 标出），候选人需要在其基础上完成优化；参考解位于 `reference-solution/`，离线验收脚本位于 `verifier/`。

## 初始 workspace 内容

- `workspace/pom.xml`：Spring Boot 3.3.5 / Java 17，依赖 web、data-jpa、validation、h2；**没有** cache / caffeine。
- `workspace/src/main/java/com/qingning/catalog/`：
  - `CatalogApplication.java`：仅 `@SpringBootApplication`，未开启缓存。
  - `domain/Product.java`：`category` 默认 EAGER、`tags` 为 `FetchType.EAGER` 集合，无 `@BatchSize`、无索引声明。
  - `repository/ProductRepository.java`：只有 `JpaRepository` 默认方法；`ReviewRepository` 只有 `findByProductId` / `countByProductId`。
  - `service/ProductService.java`：`list()` 用 `findAll()` 全表加载后在内存过滤/排序/分页，并逐商品查询评价（N+1）；`stats()` 全表加载并逐商品 `countByProductId`；`detail()` 也逐条查评价；无缓存、无更新接口。
  - `web/ProductController.java`：无参数校验、错误体不统一（`{"error":"product not found"}`）、无 PATCH。
- `workspace/src/main/resources/`：`application.yml`（无 `app.performance`、未关闭 `open-in-view`）、`schema.sql`（建表但无任何索引）、`data/seed.json`（30 个虚构商品、5 个分类、60 条评价、8 个虚构品牌）。
- `workspace/frontend/`：Vue 3 + Vite 骨架；`App.vue` 一次拉 `pageSize=1000` 并全量渲染，`watch` 输入即请求，无请求取消、无分页缓存、无虚拟滚动；`ProductCard.vue` 直接 `<img :src>`，无懒加载。
- `workspace/README.md`：启动说明与已知性能问题清单。

## 接口契约（优化后必须满足）

统一约定：

- 所有响应 `Content-Type: application/json`；所有错误响应体统一为 `{"error": {"code": "<错误码>", "message": "<可读说明>"}}`。
- 错误码：`INVALID_PARAMS`（查询参数非法，422）、`VALIDATION_ERROR`（请求体非法，422）、`NOT_FOUND`（404）、`INTERNAL_ERROR`（500）。
- 后端基准地址 `http://localhost:8080`；前端 Vite 开发服务器 `http://localhost:5173`，`/api` 代理到 8080。

| 方法 | 路径 | 说明 | 成功 | 失败 |
|---|---|---|---|---|
| GET | `/api/health` | 健康检查 | 200 `{status:"ok", version:"1.0.0", cache:{ttlSeconds, maxSize}}` | — |
| GET | `/api/products` | 商品搜索/列表（过滤 + 排序 + 分页） | 200 `{items, page, pageSize, total, totalPages}` | 422 `INVALID_PARAMS` |
| GET | `/api/products/{id}` | 商品详情（含最近 5 条评价） | 200 `{item}` | 404 `NOT_FOUND` |
| GET | `/api/products/stats` | 目录聚合统计 | 200 `{total, byCategory, priceBuckets, avgPrice, topBrands}` | — |
| PATCH | `/api/products/{id}` | 更新价格/库存（触发缓存失效） | 200 `{item}` | 404 `NOT_FOUND`；422 `VALIDATION_ERROR` |
| GET | `/api/cache/stats` | 缓存命中观测 | 200 `{productDetail:{...}, productSearch:{...}, productStats:{...}}` | — |

### 列表与搜索 `GET /api/products`

查询参数：

- `q`：可选，trim 后最长 50 字符；对 `name` 或 `brand` 做大小写不敏感子串匹配；空串视为不过滤。
- `category`：可选，取值 `all|digital|home|outdoor|beauty|food`，默认 `all`；非法 → 422 `INVALID_PARAMS`。
- `minPrice` / `maxPrice`：可选，非负数字（BigDecimal）；`minPrice > maxPrice` → 422 `INVALID_PARAMS`。
- `page`：默认 1，必须为 ≥1 的整数；非数字或越界 → 422 `INVALID_PARAMS`。
- `pageSize`：默认 20，必须为 1–50 的整数；非数字或越界 → 422 `INVALID_PARAMS`。
- `sort`：`newest|price_asc|price_desc|rating|sales`，默认 `newest`；非法 → 422 `INVALID_PARAMS`。
  - `newest`：`created_at DESC, id DESC`；其他排序也必须追加 `id` 作为最终排序键（稳定分页，不重不漏）。

响应：

- `items[]` 字段：`id, name, category, categoryName, brand, price, stock, rating, sales, reviewCount, reviewAvg, tags, image, createdAt`（列表不返回 `description`，降低首屏 JSON 体积）。
- `total` 为过滤后总条数；`totalPages = ceil(total / pageSize)`，`total` 为 0 时 `totalPages = 0`。
- 过滤、排序、分页必须在数据库完成（`Page` + 显式 `countQuery`），禁止 `findAll()` 后内存处理。

### 详情 `GET /api/products/{id}`

- 200 `{item: {id, name, category, categoryName, brand, price, stock, rating, sales, description, image, tags, createdAt, reviews: [{id, score, content, createdAt}]}}`。
- `reviews` 为该商品最近 5 条评价（`created_at DESC`）。
- 不存在 → 404 `NOT_FOUND` 统一错误体。

### 聚合统计 `GET /api/products/stats`

- `total`：商品总数。
- `byCategory`：`{digital:8, home:7, outdoor:5, beauty:5, food:5}`（按分类计数，由种子数据决定）。
- `priceBuckets`：`{"0-100": 11, "100-500": 16, "500-1000": 2, "1000+": 1}`，区间语义 `[0,100)`、`[100,500)`、`[500,1000)`、`[1000,∞)`。
- `avgPrice`：平均价格，保留 2 位小数。
- `topBrands`：按商品数降序的前 5 个品牌 `[{brand, count}]`，数量相同按品牌名升序。
- 统计必须由数据库聚合查询（`GROUP BY` / 条件 `SUM`）完成，禁止全表加载后在 JVM 循环累加。

### 更新 `PATCH /api/products/{id}`

- 请求体：`{price?: number, stock?: integer}`，至少提供一项；`price > 0`（最多两位小数，超出四舍五入），`stock >= 0` 整数；非法 → 422 `VALIDATION_ERROR`。
- 不存在 → 404 `NOT_FOUND`。
- 成功：200 `{item}`（列表视图字段），并**失效全部三个缓存**（`productDetail` / `productSearch` / `productStats`，`allEntries = true`），保证下一次读取看到新值。
- 未传字段保持不变。

### 缓存观测 `GET /api/cache/stats`

- 返回三个缓存各自的 Caffeine 真实统计：`{hits, misses, requests, hitRate, evictions, size}`。
- 必须读取 `CacheManager` 中 Caffeine 原生缓存的 `CacheStats`，禁止写死数字。

## 性能预算（必须落地并保持前后端一致）

| 预算项 | 值 | 配置/落地位置 |
|---|---|---|
| `app.performance.search-debounce-ms` | 300 | `application.yml`；前端 `performance.js` 的 `SEARCH_DEBOUNCE_MS` |
| `app.performance.default-page-size` | 20 | `application.yml`；`PerformanceProperties`；`ProductQuery.parse` |
| `app.performance.max-page-size` | 50 | `application.yml`；`ProductQuery.parse` 超限抛 422 |
| `app.performance.cache-ttl-seconds` | 60 | `application.yml`；`CacheConfig` 的 Caffeine `expireAfterWrite(Duration.ofSeconds(...))` |
| `app.performance.cache-max-size` | 1000 | `application.yml`；`CacheConfig` 的 Caffeine `maximumSize(...)` |
| `app.performance.max-sql-per-search` | 4 | 列表搜索 SQL：count + 分页内容 + 评价批量聚合 + tags 批量加载 |
| `app.performance.max-sql-per-detail` | 2 | 详情 SQL：商品+分类+标签 1 条 + 最近 5 条评价 1 条 |
| `app.performance.cache-hit-rate-target` | 0.80 | 通过 `/api/cache/stats` 的 `hitRate` 观测 |
| 前端 `PAGE_SIZE` | 20 | `frontend/src/performance.js` |
| 前端 `VIRTUAL_OVERSCAN` | 4 | `useVirtualList.js`：仅渲染可视区 + 上下 4 行 |
| 前端 `IMAGE_ROOT_MARGIN` | `200px` | `LazyImage.vue`：IntersectionObserver `rootMargin` |
| 前端 `PAGE_CACHE_LIMIT` | 20 | `usePageCache.js`：分页结果 LRU 容量 |
| 首屏请求数 | ≤ 2 | `App.vue` onMounted 并发 `fetchProducts` + `fetchStats`，分类/品牌取自 stats |
| 搜索防抖 | 300ms | `useDebouncedRef.js` 用 `setTimeout`/`clearTimeout`，`onScopeDispose` 清理 |
| 请求取消 | 必须 | 新请求前 `AbortController.abort()` 旧请求，忽略 `AbortError` |

## 优化要求

### 后端

1. **缓存**：引入 `spring-boot-starter-cache` + `caffeine`；`@EnableCaching`；`CacheConfig` 用 `CaffeineCacheManager` 固定三个缓存名 `productDetail` / `productSearch` / `productStats`，开启 `recordStats()`，TTL 与容量来自 `PerformanceProperties`。
2. **缓存注解**：`ProductService` 的 `search` / `detail` / `stats` 分别标注 `@Cacheable(cacheNames = CacheNames.PRODUCT_*, key = "T(com.qingning.catalog.config.CacheKeys).xxx(...)")`；`update` 用 `@Caching(evict = ...)` 对三个缓存 `allEntries = true` 失效。
3. **缓存 key**：`CacheKeys.search(ProductQuery)` 必须覆盖 `q / category / minPrice / maxPrice / page / pageSize / sort` 七个维度，防止串页串条件。
4. **批量查询替代 N+1**：`ReviewRepository.aggregateByProductIds` 用 `where r.productId in :ids group by r.productId` 一次聚合整页评价数与均分；`Product.tags` 用 `@BatchSize(size = 32)`（或等价批量抓取）；`ProductService` 中不得出现 `findAll()`、`findByProductId(`、`countByProductId(`。
5. **数据库分页与稳定排序**：`ProductRepository.search` 返回 `Page<Product>`，`@Query` 参数化过滤（`:q/:category/:minPrice/:maxPrice`）+ 显式 `countQuery`，`PageRequest.of(page - 1, pageSize, sort)`；`@EntityGraph(attributePaths = {"category"})` 只抓 to-one 关联；排序追加 `id` 兜底。
6. **参数校验**：`ProductQuery.parse(...)` 统一校验并抛 `ApiException.invalidParams(...)`（422 `INVALID_PARAMS`）；`ALLOWED_CATEGORIES = Set.of("digital","home","outdoor","beauty","food")`。
7. **索引**：`schema.sql` 增加复合索引 `idx_products_category_created_id (category_id, created_at DESC, id DESC)`、`idx_products_price (price)`、`idx_products_name`、`idx_products_brand`、`idx_reviews_product (product_id, created_at DESC)`；`Product` 实体 `@Table(indexes = ...)` 同步声明核心索引。
8. **懒加载**：`Product.category` 使用 `@ManyToOne(fetch = FetchType.LAZY)`；`application.yml` 设置 `spring.jpa.open-in-view: false`、`hibernate.default_batch_fetch_size: 32`、`jdbc.batch_size: 50`。
9. **统一错误体**：`ApiExceptionHandler` 使用 `@RestControllerAdvice`，返回 `{"error":{"code","message"}}`，覆盖 404 / 422 / 500 与未知路由。

### 前端（Vue 3 + Vite）

1. `frontend/src/performance.js` 导出 `SEARCH_DEBOUNCE_MS = 300`、`PAGE_SIZE = 20`、`VIRTUAL_OVERSCAN = 4`、`IMAGE_ROOT_MARGIN = '200px'`、`PAGE_CACHE_LIMIT = 20`。
2. `api.js`：`fetchProducts(params, { signal })` 等接口透传 `AbortSignal`，错误解析 `body.error.code/message` 并抛 `ApiError`。
3. `composables/useDebouncedRef.js`：导出 `useDebouncedRef(source, delayMs)`，默认延迟 `SEARCH_DEBOUNCE_MS`，`setTimeout` + `clearTimeout` 重置，`onScopeDispose` 清理。
4. `composables/useVirtualList.js`：导出 `useVirtualList(items, options)`，定高行虚拟滚动，按 `VIRTUAL_OVERSCAN` 计算 `startIndex` / `endIndex` / `offsetY` / `visibleItems`，scroll 事件用 `requestAnimationFrame` 合并。
5. `composables/usePageCache.js`：导出 `usePageCache(limit)`，`Map` 实现分页结果 LRU（`PAGE_CACHE_LIMIT`，`store.keys().next().value` 淘汰），导出 `get/set/invalidate/invalidateAll`。
6. `components/LazyImage.vue`：`IntersectionObserver` + `rootMargin: IMAGE_ROOT_MARGIN`，未进入视口不设置 `src`（`v-if="visible"`），进入后 `disconnect()`。
7. `App.vue`：集成防抖搜索、虚拟滚动（`ref="containerRef"` + `translateY(offsetY)`）、分页缓存（加载页先查缓存、刷新 `invalidateAll()`）、加载更多、`ProductCard`；新请求前 `abort()` 旧 `AbortController` 并忽略 `AbortError`；`onMounted` 只 `Promise.all([loadPage(1), loadStats()])` 两个请求，不单独请求分类/品牌。

### 工程与交付

- 参考解必须提供完整可读的 Spring Boot 源码（`pom.xml` + Java 源码 + `application.yml` + `schema.sql` + `seed.json`）与 Vue 3 源码（`package.json` + `vite.config.js` + `src/**`）。
- 根目录 `README.md` 写明：目录结构、真实启动步骤（`mvn spring-boot:run`、`npm run dev`）、性能预算表、离线自检命令（`node verifier/run.mjs`）、优化前后对照。
- 不得残留 `TODO(21837)`、`BYPASS`、`HARDCODED`、`SKIP_CHECK` 等未完成/规避标记。

## 离线自检验收说明

本机/评审环境可能没有 Maven 与 JDK 依赖缓存，因此交付包提供**离线契约自检**：`verifier/run.mjs` 为纯 Node 脚本（零 npm 依赖，Node 18+ 即可），直接读取目标目录源码与种子数据做确定性断言，不需要启动 Spring Boot 或数据库，**无需 Maven/JDK 即可复现**。同时参考解提供 `pom.xml` 与完整可读源码，供评审在有 JDK/Maven 的环境启动服务并压测。

```bash
# 在交付包根目录执行
node verifier/run.mjs                                                             # 参考解：48 passed, 0 failed，exit 0
node verifier/run.mjs --target workspace --label workspace                        # 初始骨架：10 passed, 38 failed，exit 1
node verifier/run.mjs --target verifier/negatives/incomplete --label incomplete   # 不完整负例：10 passed, 38 failed，exit 1
node verifier/run.mjs --target verifier/negatives/hardcoded --label hardcoded     # 规避负例：21 passed, 27 failed，exit 1
```

参数：`--target <目录>` 指定被测目录（默认 `reference-solution`，相对交付包根目录或绝对路径），`--label <名称>` 指定输出标签（默认取目录名）。输出格式：每条断言 `PASS/FAIL`，结尾 `=== 结果（label）：N passed, M failed ===`；存在失败时 exit 1，否则 exit 0。

48 条断言分组：

| 分组 | 条数 | 内容 |
|---|---|---|
| A 种子数据自洽 | 8 | 30 商品 / 5 分类 / 60 评价；分类、评价、评分均分、价格库存、时间、虚构品牌、商品名唯一 |
| B 工程与依赖 | 4 | pom 结构、web/data-jpa/cache/caffeine/validation/h2、`@EnableCaching`、JPA 配置 |
| C 性能预算与配置 | 5 | `app.performance` 8 项键值、`PerformanceProperties` 字段、分页预算落地、README 预算表、前端 `performance.js` 常量 |
| D 缓存注解与失效 | 8 | 缓存名、Caffeine 配置（TTL/容量/recordStats）、三个 `@Cacheable`、`@Caching` 全量失效、搜索 key 七维度、`/api/cache/stats` 真实 `CacheStats` |
| E 查询/分页/索引/懒加载 | 9 | `Page<Product> search` + `countQuery`、参数化 JPQL、批量聚合替代 N+1、无 `findAll()`/N+1、`PageRequest.of` + `id` 兜底、参数校验、复合索引、实体索引 + LAZY、Review 详情/批量查询 |
| F 前端优化 | 9 | `AbortSignal`、防抖、虚拟滚动、分页 LRU、图片懒加载、App 集成、首屏 2 请求、请求取消、分页缓存命中与失效 |
| G 完整性与反规避 | 5 | 无 TODO/规避标记、README 命令、前端工程、统一错误体、后端约定文件齐全 |

**离线自检的契约约定**（候选人需按此命名/落位，不同正确实现只要满足本文件契约均可通过）：

- 后端路径前缀 `src/main/java/com/qingning/catalog/`：`CatalogApplication.java`、`config/{CacheNames,CacheKeys,CacheConfig,PerformanceProperties}.java`、`domain/{Category,Product,Review}.java`、`repository/{ProductRepository,ReviewRepository}.java`、`service/{ProductService,ProductQuery,SeedDataLoader}.java`、`web/{ProductController,ApiExceptionHandler,CacheStatsController}.java`。
- 前端路径前缀 `frontend/src/`：`performance.js`、`api.js`、`App.vue`、`composables/{useDebouncedRef,useVirtualList,usePageCache}.js`、`components/{ProductCard,LazyImage}.vue`。
- 关键标记：`PerformanceProperties` 绑定 8 个字段 `searchDebounceMs / defaultPageSize / maxPageSize / cacheTtlSeconds / cacheMaxSize / maxSqlPerSearch / maxSqlPerDetail / cacheHitRateTarget`；`CacheNames.PRODUCT_DETAIL/PRODUCT_SEARCH/PRODUCT_STATS` 的值为 `productDetail/productSearch/productStats`；`@Cacheable` 的 key 为 `"T(com.qingning.catalog.config.CacheKeys).detail(#id)"` / `.search(#query)` / `.stats()`；`ReviewRepository` 提供 `findTop5ByProductIdOrderByCreatedAtDesc` 与 `aggregateByProductIds`（含 `where r.productId in :ids` 与 `group by r.productId`）；`ProductQuery.ALLOWED_CATEGORIES` 为 5 个分类；`ProductRepository.search` 为 `Page<Product> search(..., Pageable)` 且带 `@Query` + `countQuery`。
- 真实运行（有 JDK 17+ / Maven 3.9+ 的环境）：`cd reference-solution && mvn spring-boot:run`（H2 内存库自动执行 `schema.sql` 并加载 `data/seed.json`）；`cd frontend && npm install && npm run dev`。`verifier/bench-sim.mjs` 提供 Node 端 SQL 次数/命中率的模型估算（非真实 JVM 压测）。

## 验收标准

1. **四件套齐全**：`task.md`、`workspace/`、`reference-solution/`、`verifier/` 齐全，根目录 `README.md` 列明每份文件用途与快速验证命令。
2. **可独立启动并稳定复现**：有 JDK/Maven 时按 README 启动 H2 + 种子数据（重启重置）并可访问 `/api/health`；离线时 `node verifier/run.mjs` 对参考解全绿（48 passed, 0 failed，exit 0）。
3. **verifier 独立设计且覆盖完整**：48 条断言覆盖种子数据自洽、接口契约、缓存注解与失效、批量查询替代 N+1、分页与索引、懒加载、前端防抖/虚拟滚动/懒加载/请求取消/分页缓存/首屏预算、统一错误体与反规避；只依赖本文件契约，不绑定参考解内部实现细节（除本文件明确约定的命名与落位）。
4. **不完整实现与规避实现不通过，不同正确实现均可通过**：初始 workspace 与 `verifier/negatives/incomplete` 为 10 passed / 38 failed（exit 1），`verifier/negatives/hardcoded` 为 21 passed / 27 failed（exit 1）；按本文件契约实现的任意合理优化方案（不限于参考解写法）均可 48/48 通过。
5. **来源与授权说明齐备**：全部源码、文档、种子数据自写，MIT LICENSE（Copyright (c) 2026 lggyx），纯虚构商品/品牌/评价数据，不含真实生产数据、有效凭证、个人隐私或第三方闭源素材。
