<script setup>
import { ref, computed, onMounted, watch } from 'vue';
import { fetchProducts, fetchStats } from './api.js';
import { PAGE_SIZE, SEARCH_DEBOUNCE_MS, ROW_HEIGHT, VIEWPORT_HEIGHT } from './performance.js';
import { useDebouncedRef } from './composables/useDebouncedRef.js';
import { useVirtualList } from './composables/useVirtualList.js';
import { usePageCache } from './composables/usePageCache.js';
import ProductCard from './components/ProductCard.vue';

const CATEGORIES = [
  { id: '', name: '全部分类' },
  { id: 'digital', name: '数码电子' },
  { id: 'home', name: '家居日用' },
  { id: 'outdoor', name: '户外运动' },
  { id: 'beauty', name: '美妆个护' },
  { id: 'food', name: '食品饮料' }
];
const SORTS = [
  { id: 'newest', name: '最新上架' },
  { id: 'price_asc', name: '价格从低到高' },
  { id: 'price_desc', name: '价格从高到低' },
  { id: 'rating', name: '评分优先' },
  { id: 'sales', name: '销量优先' }
];

const keyword = ref('');
const debouncedKeyword = useDebouncedRef(keyword, SEARCH_DEBOUNCE_MS);
const category = ref('');
const sort = ref('newest');

const items = ref([]);
const total = ref(0);
const totalPages = ref(0);
const page = ref(1);
const loading = ref(false);
const error = ref('');
const stats = ref(null);
const lastFromCache = ref(false);

const pageCache = usePageCache();
const { containerRef, visibleItems, offsetY, totalHeight } = useVirtualList(items, {
  rowHeight: ROW_HEIGHT,
  viewportHeight: VIEWPORT_HEIGHT
});

let listController = null;
let requestSeq = 0;

const querySignature = computed(() => [debouncedKeyword.value || '', category.value || '', sort.value].join('|'));
const hasMore = computed(() => page.value < totalPages.value);

function pageKey(pageNo) {
  return `${querySignature.value}#${pageNo}`;
}

function abortListRequest() {
  if (listController) {
    listController.abort();
    listController = null;
  }
}

function isAbortError(e) {
  return !!e && (e.name === 'AbortError' || e.code === 20);
}

async function loadPage(pageNo, { append = false } = {}) {
  const key = pageKey(pageNo);
  const cached = pageCache.get(key);
  if (cached) {
    lastFromCache.value = true;
    items.value = append ? [...items.value, ...cached.items] : cached.items;
    total.value = cached.total;
    totalPages.value = cached.totalPages;
    page.value = pageNo;
    return;
  }

  abortListRequest();
  listController = new AbortController();
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  lastFromCache.value = false;
  try {
    const res = await fetchProducts(
      {
        q: debouncedKeyword.value || undefined,
        category: category.value || undefined,
        sort: sort.value,
        page: pageNo,
        pageSize: PAGE_SIZE
      },
      { signal: listController.signal }
    );
    if (seq !== requestSeq) {
      return;
    }
    pageCache.set(key, res);
    items.value = append ? [...items.value, ...res.items] : res.items;
    total.value = res.total;
    totalPages.value = res.totalPages;
    page.value = pageNo;
  } catch (e) {
    if (isAbortError(e) || seq !== requestSeq) {
      return;
    }
    error.value = e.message || '商品加载失败';
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

async function loadStats() {
  try {
    stats.value = await fetchStats();
  } catch (e) {
    error.value = e.message || '统计加载失败';
  }
}

function reload() {
  abortListRequest();
  return loadPage(1);
}

function loadMore() {
  if (!hasMore.value || loading.value) {
    return;
  }
  return loadPage(page.value + 1, { append: true });
}

async function refresh() {
  pageCache.invalidateAll();
  await Promise.all([reload(), loadStats()]);
}

watch([debouncedKeyword, category, sort], () => {
  reload();
});

onMounted(() => {
  // 首屏只发 2 个请求：商品列表 + 聚合统计（分类计数/品牌 Top 均来自 stats，不单独请求）
  Promise.all([loadPage(1), loadStats()]);
});
</script>

<template>
  <main class="page">
    <header class="header">
      <div>
        <h1>青柠优选 · 商品目录</h1>
        <p class="subtitle">Caffeine 缓存 + 批量查询 + 虚拟滚动 + 防抖搜索</p>
      </div>
      <button class="ghost" type="button" :disabled="loading" @click="refresh">刷新</button>
    </header>

    <div v-if="error" class="banner" role="alert">
      {{ error }}
      <button type="button" @click="error = ''">关闭</button>
    </div>

    <section class="cards" aria-label="目录统计">
      <div class="card">
        <span class="label">商品总数</span>
        <strong>{{ stats ? stats.total : '-' }}</strong>
      </div>
      <div class="card">
        <span class="label">平均价格</span>
        <strong>{{ stats ? '¥' + stats.avgPrice : '-' }}</strong>
      </div>
      <div class="card">
        <span class="label">1000 元以上</span>
        <strong>{{ stats ? stats.priceBuckets['1000+'] : '-' }}</strong>
      </div>
      <div class="card">
        <span class="label">商品最多品牌</span>
        <strong>{{ stats && stats.topBrands.length ? stats.topBrands[0].brand : '-' }}</strong>
      </div>
    </section>

    <section class="filters" aria-label="筛选与排序">
      <input
        v-model="keyword"
        type="search"
        placeholder="搜索商品名或品牌（300ms 防抖）"
        aria-label="搜索关键词"
      />
      <select v-model="category" aria-label="分类">
        <option v-for="c in CATEGORIES" :key="c.id" :value="c.id">{{ c.name }}</option>
      </select>
      <select v-model="sort" aria-label="排序">
        <option v-for="s in SORTS" :key="s.id" :value="s.id">{{ s.name }}</option>
      </select>
      <span class="hint">共 {{ total }} 件{{ lastFromCache ? ' · 命中分页缓存' : '' }}</span>
    </section>

    <section
      ref="containerRef"
      class="viewport"
      :style="{ height: VIEWPORT_HEIGHT + 'px' }"
      aria-label="商品列表"
    >
      <div class="spacer" :style="{ height: totalHeight + 'px' }">
        <div class="window" :style="{ transform: `translateY(${offsetY}px)` }">
          <ProductCard v-for="p in visibleItems" :key="p.id" :product="p" />
        </div>
      </div>
      <p v-if="!loading && items.length === 0" class="empty">没有找到匹配的商品</p>
    </section>

    <footer class="pager">
      <span>第 {{ page }} / {{ totalPages || 1 }} 页，已加载 {{ items.length }} / {{ total }} 件</span>
      <button type="button" :disabled="!hasMore || loading" @click="loadMore">
        {{ loading ? '加载中…' : '加载更多' }}
      </button>
    </footer>
  </main>
</template>

<style>
body { margin: 0; font-family: system-ui, -apple-system, 'PingFang SC', 'Microsoft YaHei', sans-serif; background: #f7f8fa; color: #1f2933; }
.page { max-width: 980px; margin: 0 auto; padding: 24px; }
.header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.header h1 { margin: 0; font-size: 22px; }
.subtitle { margin: 4px 0 0; color: #6b7280; font-size: 13px; }
.ghost { background: #fff; border: 1px solid #d7dde3; border-radius: 6px; padding: 6px 14px; cursor: pointer; }
.banner { background: #fde8e8; color: #a4262c; padding: 8px 12px; border-radius: 6px; margin-bottom: 12px; }
.banner button { margin-left: 8px; }
.cards { display: flex; gap: 12px; margin-bottom: 16px; }
.card { flex: 1; background: #fff; border: 1px solid #e4e8ec; border-radius: 8px; padding: 12px; display: flex; flex-direction: column; gap: 4px; }
.card .label { font-size: 12px; color: #6b7280; }
.card strong { font-size: 20px; }
.filters { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; margin-bottom: 12px; }
.filters input, .filters select { padding: 6px 10px; border: 1px solid #d7dde3; border-radius: 6px; background: #fff; }
.filters input { flex: 1 1 260px; }
.hint { color: #6b7280; font-size: 13px; }
.viewport { position: relative; overflow-y: auto; background: #fff; border: 1px solid #e4e8ec; border-radius: 8px; }
.spacer { position: relative; }
.window { position: absolute; top: 0; left: 0; right: 0; padding: 0 12px; }
.empty { position: absolute; top: 40%; left: 0; right: 0; text-align: center; color: #6b7280; }
.pager { display: flex; justify-content: space-between; align-items: center; margin-top: 12px; color: #4b5563; font-size: 14px; }
.pager button { padding: 6px 16px; border-radius: 6px; border: 1px solid #d7dde3; background: #fff; cursor: pointer; }
.pager button:disabled { opacity: 0.5; cursor: not-allowed; }
</style>
