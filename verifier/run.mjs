// 独立离线契约 verifier（B5 性能优化：Vue 3 + Spring Boot 商品目录与搜索）
// 零 npm 依赖、无需 Maven/JDK/数据库：直接读取目标目录的源码、配置与种子数据做确定性断言。
// 验收依据：task.md 的接口契约、性能预算与离线自检约定。
// 用法：
//   node verifier/run.mjs                                                         # 默认验收 reference-solution
//   node verifier/run.mjs --target workspace --label workspace
//   node verifier/run.mjs --target verifier/negatives/hardcoded --label hardcoded
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(__dirname, '..');

function arg(name, def) {
  const i = process.argv.indexOf('--' + name);
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : def;
}

const target = path.resolve(root, arg('target', 'reference-solution'));
const label = arg('label', path.basename(target));

const JAVA = 'src/main/java/com/qingning/catalog';
const RES = 'src/main/resources';
const FE = 'frontend/src';

let passed = 0;
let failed = 0;
const failures = [];

function test(name, fn) {
  try {
    fn();
    passed += 1;
    console.log('PASS  ' + name);
  } catch (e) {
    failed += 1;
    failures.push(name + ': ' + e.message);
    console.log('FAIL  ' + name + ' - ' + e.message);
  }
}

function assert(cond, msg) {
  if (!cond) throw new Error(msg || 'assertion failed');
}

function read(rel) {
  const p = path.join(target, rel);
  assert(fs.existsSync(p), `缺少文件 ${rel}`);
  const text = fs.readFileSync(p, 'utf8');
  assert(text.trim().length > 0, `文件为空 ${rel}`);
  return text;
}

function readJson(rel) {
  const text = read(rel);
  try {
    return JSON.parse(text);
  } catch (e) {
    throw new Error(`${rel} 不是合法 JSON: ${e.message}`);
  }
}

function has(text, needle, what) {
  assert(text.includes(needle), `${what || '文件'}缺少 ${JSON.stringify(needle)}`);
}

function hasAll(text, needles, what) {
  const missing = needles.filter((n) => !text.includes(n));
  assert(missing.length === 0, `${what || '文件'}缺少: ${missing.join(' / ')}`);
}

function hasRe(text, re, msg) {
  assert(re.test(text), msg || `不匹配 ${re}`);
}

function listFiles(dir) {
  if (!fs.existsSync(dir)) return [];
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (['node_modules', 'target', 'dist', '.git'].includes(entry.name)) continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...listFiles(full));
    else out.push(full);
  }
  return out;
}

function ymlValue(yml, key) {
  const escaped = key.replace(/[-/\\^$*+?.()|[\]{}]/g, '\\$&');
  const m = yml.match(new RegExp(`^\\s*${escaped}:\\s*([^\\s#]+)`, 'm'));
  return m ? m[1] : null;
}

const seedPath = `${RES}/data/seed.json`;

console.log('=== 验收对象: ' + label + ' ===');

// ---------------- A. 种子数据自洽 ----------------

test('A1 种子数据: seed.json 可解析且含非空 categories/products/reviews', () => {
  const seed = readJson(seedPath);
  assert(Array.isArray(seed.categories) && seed.categories.length > 0, 'categories 必须为非空数组');
  assert(Array.isArray(seed.products) && seed.products.length > 0, 'products 必须为非空数组');
  assert(Array.isArray(seed.reviews) && seed.reviews.length > 0, 'reviews 必须为非空数组');
});

test('A2 种子数据: 30 个商品、5 个分类，id 唯一且符合 P-xxxx', () => {
  const seed = readJson(seedPath);
  assert(seed.products.length === 30, `商品数应为 30，实际 ${seed.products.length}`);
  assert(seed.categories.length === 5, `分类数应为 5，实际 ${seed.categories.length}`);
  const ids = seed.products.map((p) => p.id);
  assert(new Set(ids).size === ids.length, '商品 id 有重复');
  for (const id of ids) assert(/^P-\d{4}$/.test(id), `商品 id 非法: ${id}`);
});

test('A3 种子数据: 商品分类均有效且 5 个分类都有商品', () => {
  const seed = readJson(seedPath);
  const catIds = new Set(seed.categories.map((c) => c.id));
  const used = new Set();
  for (const p of seed.products) {
    assert(catIds.has(p.category), `商品 ${p.id} 的 category=${p.category} 不存在`);
    used.add(p.category);
  }
  for (const c of catIds) assert(used.has(c), `分类 ${c} 下没有商品`);
});

test('A4 种子数据: 评价引用有效商品、score 1–5 整数、每商品至少 2 条', () => {
  const seed = readJson(seedPath);
  const productIds = new Set(seed.products.map((p) => p.id));
  const counts = new Map();
  for (const r of seed.reviews) {
    assert(productIds.has(r.productId), `评价 ${r.id} 的 productId=${r.productId} 不存在`);
    assert(Number.isInteger(r.score) && r.score >= 1 && r.score <= 5, `评价 ${r.id} score 非法: ${r.score}`);
    assert(typeof r.content === 'string' && r.content.trim().length > 0, `评价 ${r.id} content 为空`);
    counts.set(r.productId, (counts.get(r.productId) || 0) + 1);
  }
  for (const p of seed.products) {
    assert((counts.get(p.id) || 0) >= 2, `商品 ${p.id} 评价不足 2 条`);
  }
});

test('A5 种子数据: 商品 rating 等于其评价平均分（1 位小数，容差 0.05）', () => {
  const seed = readJson(seedPath);
  for (const p of seed.products) {
    const scores = seed.reviews.filter((r) => r.productId === p.id).map((r) => r.score);
    const avg = scores.reduce((a, b) => a + b, 0) / scores.length;
    const expected = Math.round(avg * 10) / 10;
    assert(Math.abs(Number(p.rating) - expected) <= 0.05, `商品 ${p.id} rating=${p.rating} 与评价均分 ${expected} 不一致`);
  }
});

test('A6 种子数据: 价格为正且最多两位小数，库存非负整数，tags 非空', () => {
  const seed = readJson(seedPath);
  for (const p of seed.products) {
    assert(typeof p.price === 'number' && p.price > 0, `商品 ${p.id} price 非法`);
    assert(Math.abs(p.price * 100 - Math.round(p.price * 100)) < 1e-6, `商品 ${p.id} price 超过两位小数`);
    assert(Number.isInteger(p.stock) && p.stock >= 0, `商品 ${p.id} stock 非法`);
    assert(Array.isArray(p.tags) && p.tags.length > 0 && p.tags.every((t) => typeof t === 'string' && t.trim().length > 0), `商品 ${p.id} tags 非法`);
  }
});

test('A7 种子数据: 商品 createdAt 为合法 ISO 且互不重复，评价时间不早于商品', () => {
  const seed = readJson(seedPath);
  const iso = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/;
  const times = new Set();
  const created = new Map();
  for (const p of seed.products) {
    assert(iso.test(p.createdAt), `商品 ${p.id} createdAt 格式非法: ${p.createdAt}`);
    assert(!Number.isNaN(Date.parse(p.createdAt)), `商品 ${p.id} createdAt 无法解析`);
    assert(!times.has(p.createdAt), `商品 ${p.id} createdAt 与其他商品重复`);
    times.add(p.createdAt);
    created.set(p.id, Date.parse(p.createdAt));
  }
  for (const r of seed.reviews) {
    assert(iso.test(r.createdAt) && !Number.isNaN(Date.parse(r.createdAt)), `评价 ${r.id} createdAt 非法`);
    assert(Date.parse(r.createdAt) >= created.get(r.productId), `评价 ${r.id} 时间早于对应商品`);
  }
});

test('A8 种子数据: 品牌均属虚构品牌集合且至少 6 个，商品名不重复', () => {
  const seed = readJson(seedPath);
  const fictional = new Set(['Lumo', 'Aster', 'Kumo', 'Vela', 'Nori', 'Pico', 'Hana', 'Terra']);
  const brands = new Set();
  for (const p of seed.products) {
    assert(fictional.has(p.brand), `商品 ${p.id} 品牌 ${p.brand} 不在虚构品牌集合`);
    brands.add(p.brand);
  }
  assert(brands.size >= 6, `品牌种类不足 6，实际 ${brands.size}`);
  const names = seed.products.map((p) => p.name);
  assert(new Set(names).size === names.length, '商品名有重复');
});

// ---------------- B. 工程与依赖 ----------------

test('B1 pom.xml: 存在且为 Spring Boot 3.x 工程结构', () => {
  const pom = read('pom.xml');
  hasAll(pom, ['<project', '</project>', '<modelVersion>4.0.0</modelVersion>', 'spring-boot-starter-parent', '<artifactId>spring-boot-maven-plugin</artifactId>'], 'pom.xml');
  hasRe(pom, /<version>3\.\d+\.\d+<\/version>/, 'pom.xml 未使用 Spring Boot 3.x');
});

test('B2 pom.xml: 依赖含 web/data-jpa/cache/caffeine/validation/h2', () => {
  const pom = read('pom.xml');
  hasAll(pom, [
    'spring-boot-starter-web',
    'spring-boot-starter-data-jpa',
    'spring-boot-starter-cache',
    'com.github.ben-manes.caffeine',
    'spring-boot-starter-validation',
    'com.h2database'
  ], 'pom.xml 依赖');
});

test('B3 CatalogApplication: @SpringBootApplication + @EnableCaching', () => {
  const app = read(`${JAVA}/CatalogApplication.java`);
  hasAll(app, ['@SpringBootApplication', '@EnableCaching', 'SpringApplication.run'], 'CatalogApplication');
});

test('B4 application.yml: open-in-view=false、ddl-auto=none、sql.init.mode=always、H2 数据源', () => {
  const yml = read(`${RES}/application.yml`);
  hasAll(yml, ['open-in-view: false', 'ddl-auto: none', 'mode: always', 'jdbc:h2:mem', 'schema-locations: classpath:schema.sql'], 'application.yml');
});

// ---------------- C. 性能预算与配置 ----------------

test('C1 性能预算: application.yml 的 app.performance 8 项键值精确匹配', () => {
  const yml = read(`${RES}/application.yml`);
  assert(/^app:\s*$/m.test(yml), 'application.yml 缺少 app: 段');
  assert(/^\s{2}performance:\s*$/m.test(yml), 'application.yml 缺少 app.performance 段');
  const expected = {
    'search-debounce-ms': '300',
    'default-page-size': '20',
    'max-page-size': '50',
    'cache-ttl-seconds': '60',
    'cache-max-size': '1000',
    'max-sql-per-search': '4',
    'max-sql-per-detail': '2',
    'cache-hit-rate-target': '0.80'
  };
  for (const [k, v] of Object.entries(expected)) {
    const actual = ymlValue(yml, k);
    assert(actual !== null, `缺少配置键 app.performance.${k}`);
    assert(Number(actual) === Number(v), `${k} 应为 ${v}，实际 ${actual}`);
  }
});

test('C2 PerformanceProperties: @ConfigurationProperties 绑定 app.performance 且含 8 个字段', () => {
  const props = read(`${JAVA}/config/PerformanceProperties.java`);
  has(props, '@ConfigurationProperties(prefix = "app.performance")', 'PerformanceProperties');
  hasAll(props, [
    'searchDebounceMs',
    'defaultPageSize',
    'maxPageSize',
    'cacheTtlSeconds',
    'cacheMaxSize',
    'maxSqlPerSearch',
    'maxSqlPerDetail',
    'cacheHitRateTarget'
  ], 'PerformanceProperties 字段');
});

test('C3 分页预算落地: ProductQuery 使用 PerformanceProperties 的默认值与上限', () => {
  const query = read(`${JAVA}/service/ProductQuery.java`);
  hasAll(query, ['PerformanceProperties', 'getDefaultPageSize()', 'getMaxPageSize()', 'ApiException.invalidParams'], 'ProductQuery');
  hasRe(query, /(?:>|>=)\s*[\w.]*getMaxPageSize\(\)/, 'ProductQuery 未校验 pageSize 上限');
  const controller = read(`${JAVA}/web/ProductController.java`);
  has(controller, 'ProductQuery.parse(', 'ProductController 未调用 ProductQuery.parse');
});

test('C4 README: 含「性能预算」表与全部预算数字', () => {
  const readme = read('README.md');
  has(readme, '性能预算', 'README');
  hasAll(readme, ['search-debounce-ms', 'default-page-size', 'max-page-size', 'cache-ttl-seconds', 'cache-max-size', 'max-sql-per-search', 'max-sql-per-detail', 'cache-hit-rate-target'], 'README 性能预算表');
  for (const n of ['300', '20', '50', '60', '1000', '4', '2', '0.80']) {
    assert(readme.includes(n), `README 性能预算缺少数字 ${n}`);
  }
});

test('C5 前端 performance.js: 5 个性能常量值正确', () => {
  const perf = read(`${FE}/performance.js`);
  const expected = {
    SEARCH_DEBOUNCE_MS: '300',
    PAGE_SIZE: '20',
    VIRTUAL_OVERSCAN: '4',
    IMAGE_ROOT_MARGIN: '200px',
    PAGE_CACHE_LIMIT: '20'
  };
  for (const [name, val] of Object.entries(expected)) {
    const m = perf.match(new RegExp(`export\\s+const\\s+${name}\\s*=\\s*([^;]+);`));
    assert(m, `performance.js 缺少 export const ${name}`);
    const raw = m[1].trim().replace(/^['"]|['"]$/g, '');
    assert(raw === val, `${name} 应为 ${val}，实际 ${m[1].trim()}`);
  }
});

// ---------------- D. 缓存注解与失效 ----------------

test('D1 CacheNames: 定义 productDetail/productSearch/productStats 三个缓存名', () => {
  const names = read(`${JAVA}/config/CacheNames.java`);
  hasAll(names, [
    'PRODUCT_DETAIL = "productDetail"',
    'PRODUCT_SEARCH = "productSearch"',
    'PRODUCT_STATS = "productStats"'
  ], 'CacheNames');
});

test('D2 CacheConfig: CaffeineCacheManager + TTL + 最大容量 + recordStats', () => {
  const cfg = read(`${JAVA}/config/CacheConfig.java`);
  hasAll(cfg, [
    'CaffeineCacheManager',
    'expireAfterWrite(Duration.ofSeconds',
    'maximumSize(',
    'recordStats()',
    'CacheNames.PRODUCT_DETAIL',
    'CacheNames.PRODUCT_SEARCH',
    'CacheNames.PRODUCT_STATS',
    'properties.getCacheTtlSeconds()',
    'properties.getCacheMaxSize()'
  ], 'CacheConfig');
});

test('D3 缓存: 详情 @Cacheable 使用 productDetail 且 key 由 CacheKeys.detail 生成', () => {
  const svc = read(`${JAVA}/service/ProductService.java`);
  hasRe(svc, /@Cacheable\s*\(\s*cacheNames\s*=\s*CacheNames\.PRODUCT_DETAIL\s*,\s*key\s*=\s*"[^"]*CacheKeys\)\.detail\(#id\)"/, '详情 @Cacheable 注解不符合契约');
});

test('D4 缓存: 搜索 @Cacheable 使用 productSearch 且 key 由 CacheKeys.search(#query) 生成', () => {
  const svc = read(`${JAVA}/service/ProductService.java`);
  hasRe(svc, /@Cacheable\s*\(\s*cacheNames\s*=\s*CacheNames\.PRODUCT_SEARCH\s*,\s*key\s*=\s*"[^"]*CacheKeys\)\.search\(#query\)"/, '搜索 @Cacheable 注解不符合契约');
});

test('D5 缓存: 统计 @Cacheable 使用 productStats 且 key 由 CacheKeys.stats 生成', () => {
  const svc = read(`${JAVA}/service/ProductService.java`);
  hasRe(svc, /@Cacheable\s*\(\s*cacheNames\s*=\s*CacheNames\.PRODUCT_STATS\s*,\s*key\s*=\s*"[^"]*CacheKeys\)\.stats\(\)"/, '统计 @Cacheable 注解不符合契约');
});

test('D6 缓存失效: 更新方法 @Caching/@CacheEvict 对三个缓存 allEntries 失效', () => {
  const svc = read(`${JAVA}/service/ProductService.java`);
  assert(/@Caching\s*\(\s*evict\s*=\s*\{/.test(svc), '缺少 @Caching(evict = {...}) 失效声明');
  for (const cacheName of ['PRODUCT_DETAIL', 'PRODUCT_SEARCH', 'PRODUCT_STATS']) {
    hasRe(
      svc,
      new RegExp(`@CacheEvict\\s*\\(\\s*cacheNames\\s*=\\s*CacheNames\\.${cacheName}\\s*,\\s*allEntries\\s*=\\s*true\\s*\\)`),
      `缺少 ${cacheName} 的 @CacheEvict(allEntries = true)`
    );
  }
});

test('D7 CacheKeys.search: 覆盖 q/category/minPrice/maxPrice/page/pageSize/sort 七个维度', () => {
  const keys = read(`${JAVA}/config/CacheKeys.java`);
  hasAll(keys, ['"q="', '"category="', '"minPrice="', '"maxPrice="', '"page="', '"pageSize="', '"sort="', 'query.sort().code()'], 'CacheKeys.search');
});

test('D8 缓存观测: /api/cache/stats 基于 Caffeine CacheStats 暴露命中率', () => {
  const ctrl = read(`${JAVA}/web/CacheStatsController.java`);
  hasAll(ctrl, ['/api/cache', 'CacheStats', 'hitCount()', 'missCount()', 'hitRate()', 'evictionCount()', 'getNativeCache()'], 'CacheStatsController');
});

// ---------------- E. 查询、分页、索引、懒加载 ----------------

test('E1 ProductRepository: JpaRepository + 数据库分页 search（@Query + countQuery）', () => {
  const repo = read(`${JAVA}/repository/ProductRepository.java`);
  hasAll(repo, ['extends JpaRepository<Product, String>', 'Page<Product> search(', '@Query(', 'countQuery', 'Pageable pageable'], 'ProductRepository');
});

test('E2 搜索 SQL: 参数化过滤 q/category/minPrice/maxPrice 且无字符串拼接', () => {
  const repo = read(`${JAVA}/repository/ProductRepository.java`);
  hasAll(repo, [
    ':q',
    ':category',
    ':minPrice',
    ':maxPrice',
    'lower(p.name)',
    'lower(p.brand)',
    'p.category.id = :category',
    'p.price >= :minPrice',
    'p.price <= :maxPrice'
  ], 'ProductRepository.search');
  assert(!/\+\s*["']\s*(?:where|and|order)/i.test(repo), '不应使用字符串拼接 SQL');
});

test('E3 批量查询替代 N+1: tags 批量加载 + 评价 IN/GROUP BY 聚合被服务按页调用', () => {
  const product = read(`${JAVA}/domain/Product.java`);
  const productRepo = read(`${JAVA}/repository/ProductRepository.java`);
  const tagsBatch = product.includes('@BatchSize(')
    || product.includes('@EntityGraph')
    || /@EntityGraph\s*\([^)]*"tags"/.test(productRepo);
  assert(tagsBatch, 'Product.tags 缺少批量加载（@BatchSize 或 @EntityGraph）');
  const reviewRepo = read(`${JAVA}/repository/ReviewRepository.java`);
  hasAll(reviewRepo, ['aggregateByProductIds', 'where r.productId in :ids', 'group by r.productId'], 'ReviewRepository');
  const svc = read(`${JAVA}/service/ProductService.java`);
  has(svc, 'reviewRepository.aggregateByProductIds(ids)', 'ProductService 未按页调用批量聚合');
});

test('E4 消除全表扫描与逐条查询: ProductService 无 findAll()、无 findByProductId( / countByProductId(', () => {
  const svc = read(`${JAVA}/service/ProductService.java`);
  assert(!svc.includes('findAll()'), 'ProductService 仍在使用 findAll() 全表扫描');
  assert(!svc.includes('findByProductId('), 'ProductService 仍存在逐条 findByProductId( N+1 查询');
  assert(!svc.includes('countByProductId('), 'ProductService 仍存在逐条 countByProductId( N+1 查询');
});

test('E5 分页与稳定排序: PageRequest.of + createdAt desc + id desc 兜底', () => {
  const query = read(`${JAVA}/service/ProductQuery.java`);
  hasAll(query, ['Sort.Order.desc("createdAt")', 'Sort.Order.desc("id")', 'Sort.by('], 'ProductQuery 排序');
  const svc = read(`${JAVA}/service/ProductService.java`);
  hasAll(svc, ['PageRequest.of('], 'ProductService 分页');
  hasRe(svc, /PageRequest\.of\([^;]*page\(\)\s*-\s*1[^;]*pageSize\(\)[^;]*toSort\(\)/, 'ProductService 分页未使用 page-1 / pageSize / 排序');
});

test('E6 参数校验: ProductQuery.parse 校验 page/pageSize/category/sort/price 并抛 INVALID_PARAMS', () => {
  const query = read(`${JAVA}/service/ProductQuery.java`);
  hasAll(query, [
    'ALLOWED_CATEGORIES = Set.of("digital", "home", "outdoor", "beauty", "food")',
    'p < 1',
    'ps > properties.getMaxPageSize()',
    'ApiException.invalidParams',
    'min.compareTo(max) > 0',
    'SortOption.from(sort)'
  ], 'ProductQuery.parse');
});

test('E7 schema.sql: 复合索引 idx_products_category_created_id 与价格/评价索引', () => {
  const sql = read(`${RES}/schema.sql`);
  hasRe(sql, /CREATE INDEX IF NOT EXISTS idx_products_category_created_id ON products \(category_id, created_at DESC, id DESC\)/i, '缺少分类+时间+id 复合索引');
  hasRe(sql, /CREATE INDEX IF NOT EXISTS idx_products_price ON products \(price\)/i, '缺少价格索引');
  has(sql, 'idx_reviews_product', '缺少评价索引');
});

test('E8 实体索引与懒加载: @Table(indexes=...) + 分类 FetchType.LAZY', () => {
  const product = read(`${JAVA}/domain/Product.java`);
  hasAll(product, [
    '@Table(name = "products"',
    'indexes =',
    '@Index(name = "idx_products_category_created_id"',
    '@Index(name = "idx_products_price"',
    'fetch = FetchType.LAZY'
  ], 'Product 实体');
});

test('E9 ReviewRepository: 详情 Top5 与批量聚合查询', () => {
  const repo = read(`${JAVA}/repository/ReviewRepository.java`);
  hasAll(repo, ['findTop5ByProductIdOrderByCreatedAtDesc', 'aggregateByProductIds', 'in :ids', 'group by r.productId'], 'ReviewRepository');
});

// ---------------- F. 前端优化 ----------------

test('F1 api.js: 支持 AbortSignal 透传并解析 {error:{code,message}}', () => {
  const api = read(`${FE}/api.js`);
  hasAll(api, [
    'export function fetchProducts',
    'signal',
    'body.error',
    'err.code',
    'err.message',
    'ApiError'
  ], 'api.js');
  hasRe(api, /fetch\([\s\S]*?signal/, 'api.js 未将 signal 传入 fetch');
});

test('F2 useDebouncedRef.js: 300ms 防抖 + clearTimeout + onScopeDispose 清理', () => {
  const deb = read(`${FE}/composables/useDebouncedRef.js`);
  hasAll(deb, ['SEARCH_DEBOUNCE_MS', 'setTimeout(', 'clearTimeout(', 'onScopeDispose(', 'export function useDebouncedRef'], 'useDebouncedRef.js');
});

test('F3 useVirtualList.js: overscan 计算可视窗口 + rAF 合并 scroll', () => {
  const v = read(`${FE}/composables/useVirtualList.js`);
  hasAll(v, [
    'VIRTUAL_OVERSCAN',
    'startIndex',
    'endIndex',
    'visibleItems',
    'offsetY',
    'requestAnimationFrame(',
    'slice('
  ], 'useVirtualList.js');
  hasRe(v, /addEventListener\(\s*['"]scroll['"]/, 'useVirtualList.js 未监听 scroll 事件');
});

test('F4 usePageCache.js: Map LRU 淘汰（PAGE_CACHE_LIMIT）并导出 invalidateAll', () => {
  const c = read(`${FE}/composables/usePageCache.js`);
  hasAll(c, ['new Map()', 'PAGE_CACHE_LIMIT', 'store.keys().next().value', 'invalidateAll', 'export function usePageCache'], 'usePageCache.js');
});

test('F5 LazyImage.vue: IntersectionObserver + rootMargin 200px，未进入视口不设置 src', () => {
  const img = read(`${FE}/components/LazyImage.vue`);
  hasAll(img, ['IntersectionObserver', 'IMAGE_ROOT_MARGIN', 'rootMargin', 'visible', ':src=', 'observer.disconnect()'], 'LazyImage.vue');
  hasRe(img, /v-if="visible"|visible\s*\?/, 'LazyImage.vue 未在可见后才绑定图片');
});

test('F6 App.vue: 集成防抖/虚拟滚动/分页缓存/ProductCard 并绑定滚动容器', () => {
  const app = read(`${FE}/App.vue`);
  hasAll(app, [
    'useDebouncedRef(',
    'useVirtualList(',
    'usePageCache(',
    '<ProductCard',
    'ref="containerRef"',
    'visibleItems',
    'translateY(',
    'offsetY'
  ], 'App.vue');
});

test('F7 首屏请求预算: onMounted 仅 Promise.all([loadPage(1), loadStats()]) 两个请求', () => {
  const app = read(`${FE}/App.vue`);
  hasRe(app, /onMounted\(\(\)\s*=>\s*\{[\s\S]*?Promise\.all\(\[\s*loadPage\(1\),\s*loadStats\(\)\s*\]\)/, 'onMounted 未并发发起列表与统计两个请求');
  const api = read(`${FE}/api.js`);
  assert(!/fetchCategories|fetchBrands/.test(api), 'api.js 不应存在独立分类/品牌请求');
  assert(!/fetchCategories|fetchBrands/.test(app), 'App.vue 不应存在独立分类/品牌请求');
});

test('F8 请求取消: 新请求前 abort 旧 AbortController 并忽略 AbortError', () => {
  const app = read(`${FE}/App.vue`);
  hasAll(app, ['new AbortController()', '.abort()', 'AbortError', 'signal'], 'App.vue');
  hasRe(app, /signal\s*:\s*[\w.]+\.signal|signal\s*,/, 'App.vue 未把 AbortController.signal 传给请求');
});

test('F9 分页缓存: 加载页先查 pageCache，刷新调用 invalidateAll', () => {
  const app = read(`${FE}/App.vue`);
  hasAll(app, ['pageCache.get(', 'pageCache.set(', 'pageCache.invalidateAll()', 'page.value + 1'], 'App.vue');
});

// ---------------- G. 工程完整性与反规避 ----------------

test('G1 反规避: 目标目录不含 TODO(21837) 及 BYPASS/HARDCODED 标记', () => {
  const files = listFiles(target).filter((f) => /\.(java|js|mjs|vue|yml|yaml|sql|md|xml|json)$/.test(f));
  assert(files.length > 0, '目标目录为空');
  for (const f of files) {
    const text = fs.readFileSync(f, 'utf8');
    assert(!text.includes('TODO(21837)'), `${path.relative(target, f)} 仍含 TODO(21837)`);
    assert(!/\b(BYPASS|HARDCODED|SKIP_CHECK)\b/.test(text), `${path.relative(target, f)} 含规避标记`);
  }
});

test('G2 README: 写明离线自检命令与真实启动步骤', () => {
  const readme = read('README.md');
  hasAll(readme, ['node verifier/run.mjs', 'mvn spring-boot:run', 'npm run dev'], 'README.md');
});

test('G3 前端工程: package.json(vue3+vite)、vite.config.js 代理、index.html、main.js、ProductCard', () => {
  const pkg = readJson('frontend/package.json');
  assert(pkg.dependencies && /^\^?3\./.test(pkg.dependencies.vue || ''), 'package.json 应依赖 Vue 3');
  assert(pkg.devDependencies && pkg.devDependencies.vite, 'package.json 应包含 vite');
  const vite = read('frontend/vite.config.js');
  hasAll(vite, ['/api', 'http://localhost:8080', 'proxy'], 'vite.config.js');
  read('frontend/index.html');
  read(`${FE}/main.js`);
  read(`${FE}/components/ProductCard.vue`);
});

test('G4 统一错误体: @RestControllerAdvice 返回 {error:{code,message}} 并覆盖 404/422/500', () => {
  const handler = read(`${JAVA}/web/ApiExceptionHandler.java`);
  hasAll(handler, [
    '@RestControllerAdvice',
    'INVALID_PARAMS',
    'VALIDATION_ERROR',
    'NOT_FOUND',
    'INTERNAL_ERROR'
  ], 'ApiExceptionHandler');
  hasRe(handler, /ErrorResponse|ErrorBody|"error"/, 'ApiExceptionHandler 未构造统一错误体');
  const apiEx = read(`${JAVA}/web/ApiException.java`);
  hasAll(apiEx, ['UNPROCESSABLE_ENTITY', 'NOT_FOUND', 'INVALID_PARAMS', 'VALIDATION_ERROR'], 'ApiException');
});

test('G5 后端交付完整: 约定的 Java 文件全部存在且非空', () => {
  const files = [
    `${JAVA}/CatalogApplication.java`,
    `${JAVA}/config/CacheNames.java`,
    `${JAVA}/config/CacheKeys.java`,
    `${JAVA}/config/CacheConfig.java`,
    `${JAVA}/config/PerformanceProperties.java`,
    `${JAVA}/domain/Category.java`,
    `${JAVA}/domain/Product.java`,
    `${JAVA}/domain/Review.java`,
    `${JAVA}/repository/ProductRepository.java`,
    `${JAVA}/repository/ReviewRepository.java`,
    `${JAVA}/service/ProductService.java`,
    `${JAVA}/service/ProductQuery.java`,
    `${JAVA}/service/SeedDataLoader.java`,
    `${JAVA}/web/ProductController.java`,
    `${JAVA}/web/ApiExceptionHandler.java`,
    `${JAVA}/web/CacheStatsController.java`
  ];
  for (const f of files) read(f);
});

console.log(`\n=== 结果（${label}）：${passed} passed, ${failed} failed ===`);
if (failed > 0) {
  console.log('失败项：\n- ' + failures.join('\n- '));
  process.exit(1);
}
process.exit(0);
