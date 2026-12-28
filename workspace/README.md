# 青柠优选 · 商品目录（旧版，性能优化起点）

这是一个可运行的 Spring Boot 3.3 + Vue 3 商品目录项目，但实现方式是「能跑就行」的慢版本：后端全表扫描 + 内存分页 + N+1 查询、无缓存、无索引；前端无防抖、无请求取消、全量渲染、图片直接加载。

## 启动（有 JDK 17+ / Maven 3.9+ 的环境）

```bash
# 后端：H2 内存库，启动自动执行 schema.sql 并加载 data/seed.json
mvn spring-boot:run

# 前端（另开终端）
cd frontend
npm install
npm run dev        # http://localhost:5173，/api 代理到 8080
```

## 目录结构

```
workspace/
├── pom.xml                         # web + data-jpa + validation + h2（无 cache / caffeine）
├── src/main/java/com/qingning/catalog/
│   ├── CatalogApplication.java
│   ├── domain/{Category,Product,Review}.java   # tags EAGER、category EAGER、无索引声明
│   ├── repository/{ProductRepository,ReviewRepository,CategoryRepository}.java
│   ├── service/{ProductService,SeedDataLoader}.java  # 慢实现集中在 ProductService
│   └── web/ProductController.java
├── src/main/resources/
│   ├── application.yml             # 无 app.performance 配置
│   ├── schema.sql                  # 无索引
│   └── data/seed.json              # 30 个虚构商品、5 个分类、60 条评价
└── frontend/
    ├── package.json / vite.config.js / index.html
    └── src/{main.js,api.js,App.vue,components/ProductCard.vue}
```

## 现状与优化目标

当前版本的已知性能问题（源码中以 `TODO(21837)` 标出）：

- 列表接口 `findAll()` 全表加载后在内存过滤、排序、分页，且没有 `totalPages` 与参数校验；
- 列表/详情/统计均按商品逐条查询评价（N+1），`tags` 为 EAGER 集合进一步放大查询数；
- 没有任何缓存与失效策略，重复请求重复查库；
- `schema.sql` 没有索引，分类筛选 + 最新排序走全表扫描；
- 排序没有 `id` 兜底，分页边界可能重复或遗漏；
- 前端输入即请求、不取消旧请求、一次拉全量并全部渲染、图片无懒加载、无分页缓存。

优化后的完整接口契约、性能预算与验收方式见交付包根目录的 `task.md`；参考实现见 `reference-solution/`。
