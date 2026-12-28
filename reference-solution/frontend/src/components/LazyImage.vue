<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue';
import { IMAGE_ROOT_MARGIN } from '../performance.js';

const props = defineProps({
  src: { type: String, required: true },
  alt: { type: String, default: '' }
});

const visible = ref(false);
const imgRef = ref(null);
let observer = null;

onMounted(() => {
  if (!('IntersectionObserver' in window)) {
    visible.value = true;
    return;
  }
  observer = new IntersectionObserver(
    (entries) => {
      if (entries.some((entry) => entry.isIntersecting)) {
        visible.value = true;
        observer.disconnect();
        observer = null;
      }
    },
    { rootMargin: IMAGE_ROOT_MARGIN, threshold: 0.01 }
  );
  if (imgRef.value) {
    observer.observe(imgRef.value);
  }
});

onBeforeUnmount(() => {
  if (observer) {
    observer.disconnect();
    observer = null;
  }
});
</script>

<template>
  <div ref="imgRef" class="lazy-image">
    <img v-if="visible" :src="props.src" :alt="props.alt" loading="lazy" decoding="async" />
    <div v-else class="lazy-image__placeholder" aria-hidden="true"></div>
  </div>
</template>

<style scoped>
.lazy-image { width: 100%; aspect-ratio: 4 / 3; background: #eef1f4; border-radius: 8px; overflow: hidden; }
.lazy-image img { width: 100%; height: 100%; object-fit: cover; display: block; }
.lazy-image__placeholder { width: 100%; height: 100%; background: linear-gradient(90deg, #eef1f4 25%, #f7f8fa 37%, #eef1f4 63%); }
</style>
