import { ref, computed } from 'vue';

/**
 * 规避负例：名叫虚拟滚动，实际把全部 items 都渲染出来（没有窗口计算与 overscan）。
 */
export function useVirtualList(items) {
  const containerRef = ref(null);
  const visibleItems = computed(() => items.value);
  const offsetY = computed(() => 0);
  const totalHeight = computed(() => items.value.length * 116);
  return { containerRef, visibleItems, offsetY, totalHeight };
}
