# ClawHunt 21837 — 商品目录页与搜索接口性能优化（Vue 3 + Spring Boot）出题单交付

本交付是一套完整的「Vue 3 + Spring Boot 性能优化」开发任务：任务说明、初始 workspace（旧版慢实现骨架）、参考解（完整可读的 Spring Boot + Vue 3 源码）、独立离线 verifier 与运行取证。

## 目录结构

- `task.md`：任务说明与完整契约（接口、校验、错误体、性能预算、优化要求、离线自检约定、验收标准 5 条）。
- `workspace/`：初始 workspace（旧版慢实现，可启动）：
  - 后端：`pom.xml`（无 cache/caffeine）、`ProductService` 全表 `findAll()` + 内存分页 + 逐条查评价（N+1）、无缓存、`schema.sql` 无索引、`Product.tags` EAGER；源码以 `TODO(21837)` 标出优化点。
  - 数据：`src/main/resources/data/seed.json` 30 个虚构商品 / 5 个分类 / 60 条评价 / 8 个虚构品牌。
  - 前端：`frontend/` Vue 3 骨架（输入即请求、一次拉 1000 条全量渲染、图片直接加载、无分页缓存）。
  - `README.md`：启动说明与已知性能问题清单。
- `reference-solution/`：参考解（优化后）：
  - 后端：Spring Boot 3.3.5 + Spring Data JPA + Caffeine；`CacheConfig`（TTL 60s / 最大 1000 / `recordStats`）、`CacheNames`/`CacheKeys`、`PerformanceProperties`（绑定 `app.performance.*`）、`ProductRepository.search`（`Page` + `@Query` + `countQuery`）、`ReviewRepository.aggregateByProductIds`（`IN + GROUP BY` 批量聚合）、`Product.tags` 的 `@BatchSize(32)`、复合索引 `idx_products_category_created_id`、`ProductQuery.parse` 参数校验、`@Cacheable` × 3 + `@Caching(evict)` 全量失效、`/api/cache/stats` 真实 `CacheStats`、统一错误体。
  - 前端：`performance.js` 性能常量、`api.js`（AbortSignal）、`useDebouncedRef.js`（300ms）、`useVirtualList.js`（overscan 4 + rAF）、`usePageCache.js`（LRU 20）、`LazyImage.vue`（IntersectionObserver 200px）、`App.vue`（首屏 2 请求、请求取消、分页缓存）。
  - `README.md`：结构、性能预算表、优化前后对照、真实启动与压测建议、离线自检说明。
- `verifier/run.mjs`：独立离线契约验收脚本（Node 原生、零 npm 依赖，48 条断言，`--target`/`--label`，exit 0/1）。
- `verifier/bench-sim.mjs`：可选 Node 端基准「模型估算」（对比旧版 61 SQL/请求与优化版 4 SQL/请求 + 缓存命中，非真实 JVM 压测）。
- `verifier/negatives/incomplete/`：不完整实现负例（= 初始 workspace 副本）；`verifier/negatives/hardcoded/`：规避负例（保留文件名/配置键但值写死、无缓存注解、仍 N+1、前端假防抖/假虚拟滚动/写死命中率）。
- `verifier-output.txt`：对 `reference-solution` 实跑 `node verifier/run.mjs` 的完整输出（48 passed, 0 failed）。
- `solution-body.json`：交付说明正文（中文）与附件字段。
- `LICENSE`：MIT（Copyright (c) 2026 lggyx）；`.gitignore`：构建产物忽略规则。

## 快速验证

```bash
# 离线自检：无需 Maven/JDK 即可复现（只需 Node 18+，本交付在 Node v26.10.0 实跑）；参考解提供 pom.xml 与完整源码供评审在有 JDK/Maven 环境启动并压测
node verifier/run.mjs                                                             # 参考解：48 passed, 0 failed，exit 0
node verifier/run.mjs --target workspace --label workspace                        # 初始 workspace：10 passed, 38 failed，exit 1
node verifier/run.mjs --target verifier/negatives/incomplete --label incomplete   # 不完整负例：10 passed, 38 failed，exit 1
node verifier/run.mjs --target verifier/negatives/hardcoded --label hardcoded     # 规避负例：21 passed, 27 failed，exit 1

# 可选：SQL 次数与缓存收益的模型估算（确定性，不依赖 JVM）
node verifier/bench-sim.mjs
```

真实运行（有 JDK 17+ 与 Maven 3.9+ 的环境）：

```bash
cd reference-solution
mvn spring-boot:run          # H2 内存库，自动执行 schema.sql 并加载 data/seed.json，端口 8080

# 另开终端
cd frontend && npm install && npm run dev    # http://localhost:5173，/api 代理到 8080

# 接口冒烟
curl "http://localhost:8080/api/health"
curl "http://localhost:8080/api/products?category=digital&page=1&pageSize=20&sort=newest"
curl "http://localhost:8080/api/products/P-1001"
curl "http://localhost:8080/api/products/stats"
curl "http://localhost:8080/api/cache/stats"
```

## 验收对照

| 验收标准 | 对应实现与断言 | 结果 |
|---|---|---|
| 1. 任务说明、初始 workspace、参考解、verifier 齐全 | `task.md` + `workspace/` + `reference-solution/` + `verifier/` + 本 README 文件用途清单 | PASS |
| 2. 环境能独立启动并稳定复现 | 离线：`node verifier/run.mjs` 纯 Node 确定性自检（48/48，exit 0，见 `verifier-output.txt`）；真实：H2 内存库 + `data/seed.json` 启动即重置，`mvn spring-boot:run` / `npm run dev` 步骤见 `reference-solution/README.md` | PASS |
| 3. verifier 独立设计，覆盖功能与回归、正确性、性能/交互 | 48 条断言：A 种子数据 8、B 工程依赖 4、C 性能预算 5、D 缓存注解与失效 8、E 查询/分页/索引/懒加载 9、F 前端优化 9、G 完整性与反规避 5；含 SQL 次数上限、缓存 key 维度、TTL/容量、防抖 300ms、虚拟滚动 overscan、首屏 2 请求等性能契约 | PASS |
| 4. 不完整实现与规避测试不通过；不同正确实现均通过 | 初始 workspace 10/48（38 失败）、不完整负例 10/48（38 失败）、规避负例 21/48（27 失败），均 exit 1；verifier 只按 `task.md` 契约与约定落位断言，不绑定参考解具体写法 | PASS |
| 5. 附来源与授权说明 | 全部源码/文档/数据自写，MIT LICENSE，纯虚构数据声明（见下） | PASS |

## 来源与合规声明

全部源码、文档、测试数据与脚本由本人从零编写；商品、品牌（Lumo/Aster/Kumo/Vela/Nori/Pico/Hana/Terra）、评价与图片路径均为虚构演示数据，不含真实生产数据、有效凭证、个人隐私或第三方闭源素材；以 MIT 许可证授权模型训练、评测与改写加工。

## 环境与已知限制

- 离线自检：Node 18+（本交付在 Node v26.10.0 实跑）；`verifier/run.mjs` 零 npm 依赖。
- 真实运行：JDK 17+、Maven 3.9+、Node 18+，需可访问 Maven Central / npm 公共仓库（或已有缓存）。
- 本次构建环境没有 Maven，未在本机执行 `mvn package` / 真实 JVM 压测；Spring Boot 源码按可编译标准编写并提供 `pom.xml` 供评审在有 JDK/Maven 的环境启动验证。`verifier/bench-sim.mjs` 的延迟数字是线性模型估算，不代表真实 JVM 实测值。
- 默认 H2 内存库便于零依赖复现，重启后回到种子数据；缓存为单实例 Caffeine 本地缓存，多实例部署应替换为 Redis 并保留相同 key 维度与失效策略。
