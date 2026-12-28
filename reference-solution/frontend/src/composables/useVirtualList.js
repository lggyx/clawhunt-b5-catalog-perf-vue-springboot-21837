import { ref, computed, onMounted, onBeforeUnmount } from 'vue';
import { VIRTUAL_OVERSCAN } from '../performance.js';

/**
 * 定高行虚拟滚动：只渲染可视区 + overscan 的行，滚动事件用 requestAnimationFrame 合并。
 * 列表总高度由 totalHeight 撑开，窗口内容通过 translateY(offsetY) 定位。
 */
export function useVirtualList(items, options = {}) {
  const rowHeight = options.rowHeight ?? 116;
  const viewportHeight = options.viewportHeight ?? 580;
  const overscan = options.overscan ?? VIRTUAL_OVERSCAN;

  const containerRef = ref(null);
  const scrollTop = ref(0);
  let rafId = 0;
  let pendingTop = 0;

  function onScroll(event) {
    pendingTop = event.target.scrollTop;
    if (rafId) {
      return;
    }
    rafId = requestAnimationFrame(() => {
      rafId = 0;
      scrollTop.value = pendingTop;
    });
  }

  const startIndex = computed(() => Math.max(0, Math.floor(scrollTop.value / rowHeight) - overscan));
  const endIndex = computed(() =>
    Math.min(items.value.length, Math.ceil((scrollTop.value + viewportHeight) / rowHeight) + overscan)
  );
  const visibleItems = computed(() => items.value.slice(startIndex.value, endIndex.value));
  const offsetY = computed(() => startIndex.value * rowHeight);
  const totalHeight = computed(() => items.value.length * rowHeight);

  onMounted(() => {
    const el = containerRef.value;
    if (el) {
      el.addEventListener('scroll', onScroll, { passive: true });
    }
  });

  onBeforeUnmount(() => {
    const el = containerRef.value;
    if (el) {
      el.removeEventListener('scroll', onScroll);
    }
    if (rafId) {
      cancelAnimationFrame(rafId);
      rafId = 0;
    }
  });

  return { containerRef, visibleItems, offsetY, totalHeight, startIndex, endIndex };
}
