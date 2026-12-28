# 规避负例：青柠优选商品目录（表面合规，实际未优化）

> 本目录用于验证 verifier 的反规避能力：文件名、类名、配置键名大多与参考解一致，
> 但关键逻辑仍是旧实现或写死指标，试图骗过“只看文件名/注释”的检查。

## 快速开始

```bash
mvn spring-boot:run
cd frontend && npm install && npm run dev
node verifier/run.mjs --target verifier/negatives/hardcoded --label hardcoded
```

## 性能预算（README 写死指标，实际代码未落地）

| 指标 | 声明值 | 说明 |
|---|---|---|
| search-debounce-ms | 300 | 实际 performance.js 写的是 0 |
| default-page-size | 20 | 实际前端一次拉 100 条 |
| max-page-size | 50 | 配置写死 500 |
| cache-ttl-seconds | 60 | 实际 Caffeine 写死 1 小时 |
| cache-max-size | 1000 | 实际 maximumSize(10) |
| max-sql-per-search | 4 | 实际 findAll + 逐条查询（N+1） |
| max-sql-per-detail | 2 | 实际仍逐条查询评价 |
| cache-hit-rate-target | 0.80 | /api/cache/stats 直接写死 0.999 |

“压测结果”（写死）：p95 8ms，首屏 1 个请求，缓存命中率 99.9%，SQL 平均 1 次/请求。
