<script setup>
const props = defineProps({
  product: { type: Object, required: true }
});
</script>

<template>
  <article class="card">
    <!-- TODO(21837): 图片直接加载，未做懒加载 -->
    <img class="card__image" :src="props.product.image" :alt="props.product.name" />
    <div class="card__body">
      <h3>{{ props.product.name }}</h3>
      <p>{{ props.product.brand }} · {{ props.product.categoryName }}</p>
      <p class="price">¥{{ Number(props.product.price).toFixed(2) }}</p>
      <p>评分 {{ props.product.rating }} · 评价 {{ props.product.reviewCount }} 条 · 库存 {{ props.product.stock }}</p>
    </div>
  </article>
</template>

<style scoped>
.card { display: flex; gap: 12px; padding: 8px 4px; border-bottom: 1px solid #edf0f3; }
.card__image { width: 132px; height: 99px; object-fit: cover; border-radius: 8px; }
.card__body h3 { margin: 0 0 4px; font-size: 15px; }
.card__body p { margin: 2px 0; font-size: 12px; color: #6b7280; }
.price { color: #d9480f; font-size: 16px; font-weight: 600; }
</style>
