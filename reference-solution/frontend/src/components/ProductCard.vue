<script setup>
import LazyImage from './LazyImage.vue';

const props = defineProps({
  product: { type: Object, required: true }
});

function formatPrice(value) {
  return '¥' + Number(value).toFixed(2);
}
</script>

<template>
  <article class="card" :data-id="props.product.id">
    <LazyImage :src="props.product.image" :alt="props.product.name" />
    <div class="card__body">
      <h3 class="card__name">{{ props.product.name }}</h3>
      <p class="card__meta">{{ props.product.brand }} · {{ props.product.categoryName }}</p>
      <p class="card__price">{{ formatPrice(props.product.price) }}</p>
      <p class="card__stats">
        评分 {{ props.product.rating }} · 评价 {{ props.product.reviewCount }} 条 · 库存 {{ props.product.stock }}
      </p>
    </div>
  </article>
</template>

<style scoped>
.card { display: flex; gap: 12px; height: 108px; padding: 8px 4px; border-bottom: 1px solid #edf0f3; box-sizing: border-box; }
.card :deep(.lazy-image) { width: 132px; flex: 0 0 132px; }
.card__body { min-width: 0; display: flex; flex-direction: column; justify-content: center; gap: 2px; }
.card__name { margin: 0; font-size: 15px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.card__meta { margin: 0; font-size: 12px; color: #6b7280; }
.card__price { margin: 0; font-size: 16px; color: #d9480f; font-weight: 600; }
.card__stats { margin: 0; font-size: 12px; color: #6b7280; }
</style>
