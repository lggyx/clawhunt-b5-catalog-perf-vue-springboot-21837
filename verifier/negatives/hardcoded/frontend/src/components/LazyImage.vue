<script setup>
const props = defineProps({
  src: { type: String, required: true },
  alt: { type: String, default: '' }
});
</script>

<template>
  <!-- 规避负例：直接渲染 img，没有 IntersectionObserver，也没有 rootMargin -->
  <div class="lazy-image">
    <img :src="props.src" :alt="props.alt" />
  </div>
</template>

<style scoped>
.lazy-image { width: 100%; aspect-ratio: 4 / 3; background: #eef1f4; border-radius: 8px; overflow: hidden; }
.lazy-image img { width: 100%; height: 100%; object-fit: cover; display: block; }
</style>
