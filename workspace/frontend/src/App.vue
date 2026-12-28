<script setup>
import { ref, onMounted, watch } from 'vue';
import { fetchProducts, fetchStats } from './api.js';
import ProductCard from './components/ProductCard.vue';

const keyword = ref('');
const category = ref('');
const sort = ref('newest');
const items = ref([]);
const total = ref(0);
const stats = ref(null);
const error = ref('');

// TODO(21837): 旧版性能问题——
//   1. 每次输入立即请求（无防抖）；
//   2. 不取消上一次请求，慢响应可能覆盖新结果；
//   3. 一次性拉全量（pageSize=1000）且全部渲染（无虚拟滚动）；
//   4. 图片无懒加载；
//   5. 无分页缓存，切换筛选/排序反复请求同一页。
async function loadProducts() {
  try {
    const res = await fetchProducts({
      q: keyword.value,
      category: category.value,
      sort: sort.value,
      page: 1,
      pageSize: 1000
    });
    items.value = res.items;
    total.value = res.total;
  } catch (e) {
    error.value = e.message;
  }
}

async function loadStats() {
  try {
    stats.value = await fetchStats();
  } catch (e) {
    error.value = e.message;
  }
}

watch([keyword, category, sort], loadProducts);

onMounted(() => {
  loadProducts();
  loadStats();
});
</script>

<template>
  <main class="page">
    <h1>青柠优选 · 商品目录（旧版）</h1>
    <div v-if="error" class="banner">{{ error }}</div>

    <section v-if="stats" class="cards">
      <div>商品总数：{{ stats.total }}</div>
      <div>平均价格：¥{{ stats.avgPrice }}</div>
      <div>1000 元以上：{{ stats.priceBuckets['1000+'] }}</div>
    </section>

    <section class="filters">
      <input v-model="keyword" placeholder="搜索商品名或品牌" />
      <select v-model="category">
        <option value="">全部分类</option>
        <option value="digital">数码电子</option>
        <option value="home">家居日用</option>
        <option value="outdoor">户外运动</option>
        <option value="beauty">美妆个护</option>
        <option value="food">食品饮料</option>
      </select>
      <select v-model="sort">
        <option value="newest">最新上架</option>
        <option value="price_asc">价格从低到高</option>
        <option value="price_desc">价格从高到低</option>
        <option value="rating">评分优先</option>
        <option value="sales">销量优先</option>
      </select>
      <span>共 {{ total }} 件</span>
    </section>

    <section class="list">
      <ProductCard v-for="p in items" :key="p.id" :product="p" />
    </section>
  </main>
</template>

<style>
body { margin: 0; font-family: system-ui, sans-serif; background: #f7f8fa; }
.page { max-width: 980px; margin: 0 auto; padding: 24px; }
.banner { background: #fde8e8; color: #a4262c; padding: 8px 12px; margin-bottom: 12px; }
.cards { display: flex; gap: 16px; margin-bottom: 12px; }
.filters { display: flex; gap: 8px; margin-bottom: 12px; }
.list { background: #fff; border: 1px solid #e4e8ec; border-radius: 8px; padding: 0 12px; }
</style>
