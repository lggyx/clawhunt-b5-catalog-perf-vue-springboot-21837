import { ref } from 'vue';

/**
 * 规避负例：名义上是防抖，实际每次输入立即更新（delay 0 且不清理定时器）。
 */
export function useDebouncedRef(source, delayMs = 0) {
  const debounced = ref(source.value);
  setTimeout(() => {
    debounced.value = source.value;
  }, delayMs);
  return debounced;
}
