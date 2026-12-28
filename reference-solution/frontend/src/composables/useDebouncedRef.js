import { ref, watch, onScopeDispose } from 'vue';
import { SEARCH_DEBOUNCE_MS } from '../performance.js';

/**
 * 把高频变化的源 ref 转成防抖后的 ref（默认 300ms）。
 * 每次输入重置定时器，组件卸载/作用域销毁时清理，避免无效请求与内存泄漏。
 */
export function useDebouncedRef(source, delayMs = SEARCH_DEBOUNCE_MS) {
  const debounced = ref(source.value);
  let timer = null;

  watch(source, (value) => {
    if (timer !== null) {
      clearTimeout(timer);
    }
    timer = setTimeout(() => {
      debounced.value = value;
      timer = null;
    }, delayMs);
  });

  onScopeDispose(() => {
    if (timer !== null) {
      clearTimeout(timer);
      timer = null;
    }
  });

  return debounced;
}
