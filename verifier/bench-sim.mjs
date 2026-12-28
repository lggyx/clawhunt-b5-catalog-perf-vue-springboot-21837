// 可选：Node 端基准“模型估算”脚本（不是真实 JVM 压测，仅用确定性请求序列对比 SQL 次数与缓存收益）。
// 用法：node verifier/bench-sim.mjs
// 说明：真实性能需在有 JDK/Maven 的环境执行 mvn spring-boot:run 后用 curl/压测工具验证，
//       见 reference-solution/README.md 的“真实启动”与“压测建议”。
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(__dirname, '..');
const seed = JSON.parse(fs.readFileSync(path.join(root, 'reference-solution/src/main/resources/data/seed.json'), 'utf8'));

const PRODUCT_COUNT = seed.products.length;
const REVIEW_COUNT = seed.reviews.length;
const CACHE_TTL_SECONDS = 60;
const CACHE_MAX_SIZE = 1000;
const MAX_SQL_PER_SEARCH = 4;

// 40 次目录列表请求的确定性序列（模拟用户浏览：重复访问同一筛选/翻页）
const requests = [];
for (let i = 0; i < 16; i++) requests.push({ key: 'category=digital&page=1&sort=newest', label: '数码第 1 页' });
for (let i = 0; i < 8; i++) requests.push({ key: 'q=耳机&page=1&sort=newest', label: '搜索“耳机”' });
for (let i = 0; i < 8; i++) requests.push({ key: 'all&page=1&sort=newest', label: '全部第 1 页' });
for (let i = 0; i < 4; i++) requests.push({ key: 'category=home&page=1&sort=newest', label: '家居第 1 页' });
for (let i = 0; i < 4; i++) requests.push({ key: 'all&page=2&sort=newest', label: '全部第 2 页' });

// 旧版（workspace）：findAll 全表 1 次 + tags EAGER 逐商品 N 次 + 评价逐商品 N 次
const naiveSqlPerRequest = 1 + PRODUCT_COUNT + PRODUCT_COUNT;
// 优化版（reference）：count + 分页内容 + 评价批量聚合 + tags 批量加载 = 4；缓存命中 0
const cache = new Map();
let optSql = 0;
let hits = 0;
let misses = 0;
for (const req of requests) {
  if (cache.has(req.key)) {
    hits += 1;
    continue;
  }
  misses += 1;
  cache.set(req.key, true);
  optSql += MAX_SQL_PER_SEARCH;
}

const naiveSql = naiveSqlPerRequest * requests.length;
const sqlPerRequestNaive = naiveSqlPerRequest;
const sqlPerRequestOpt = optSql / requests.length;
const hitRate = hits / requests.length;

// 成本模型（仅用于量级对比）：每条 SQL 3ms + 每次 HTTP/序列化 4ms；缓存命中只付 HTTP 成本
const SQL_MS = 3;
const HTTP_MS = 4;
const naiveLatencies = requests.map(() => naiveSqlPerRequest * SQL_MS + HTTP_MS);
const optLatencies = requests.map((req) => {
  const firstIndex = requests.findIndex((r) => r.key === req.key);
  return firstIndex === requests.indexOf(req) ? MAX_SQL_PER_SEARCH * SQL_MS + HTTP_MS : HTTP_MS;
});
function p95(values) {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.floor(sorted.length * 0.95) - 1] ?? sorted[sorted.length - 1];
}

console.log('=== 模型估算（非真实 JVM 压测）===');
console.log(`种子数据：${PRODUCT_COUNT} 个商品 / ${REVIEW_COUNT} 条评价；请求序列：${requests.length} 次目录列表请求`);
console.log(`缓存配置：TTL ${CACHE_TTL_SECONDS}s / 最大 ${CACHE_MAX_SIZE} 条；每页 SQL 上限 ${MAX_SQL_PER_SEARCH}`);
console.log('');
console.log('指标                         旧版(workspace)      优化版(reference)');
console.log(`单次列表 SQL（未命中缓存）   ${String(sqlPerRequestNaive).padEnd(20)} ${MAX_SQL_PER_SEARCH}`);
console.log(`40 次请求总 SQL              ${String(naiveSql).padEnd(20)} ${optSql}`);
console.log(`平均 SQL / 请求              ${String(sqlPerRequestNaive).padEnd(20)} ${sqlPerRequestOpt.toFixed(2)}`);
console.log(`缓存命中率                   0.00                 ${hitRate.toFixed(2)}（${hits} 命中 / ${misses} 未命中）`);
console.log(`p95 延迟估算（模型）         ${String(p95(naiveLatencies) + 'ms').padEnd(20)} ${p95(optLatencies) + 'ms'}`);
console.log(`首屏请求数                   2（一次拉 1000 条） 2（20 条/页，分类/品牌来自 stats）`);
console.log('');
console.log('说明：延迟为「SQL 次数 × 3ms + HTTP 4ms」的线性估算，用于展示量级差异；');
console.log('      真实性能请在 JDK 17+ / Maven 环境执行 mvn spring-boot:run 后用 /api/cache/stats 与压测工具验证。');
