import { PAGE_CACHE_LIMIT } from '../performance.js';

/**
 * 分页结果 LRU 缓存：key = 查询签名|page。
 * 回到已浏览页时直接命中缓存，不重复请求；写操作/手动刷新后调用 invalidateAll。
 */
export function usePageCache(limit = PAGE_CACHE_LIMIT) {
  const store = new Map();

  function get(key) {
    if (!store.has(key)) {
      return undefined;
    }
    const value = store.get(key);
    store.delete(key);
    store.set(key, value);
    return value;
  }

  function set(key, value) {
    if (store.has(key)) {
      store.delete(key);
    }
    store.set(key, value);
    while (store.size > limit) {
      const oldest = store.keys().next().value;
      store.delete(oldest);
    }
    return value;
  }

  function invalidate(key) {
    store.delete(key);
  }

  function invalidateAll() {
    store.clear();
  }

  return { get, set, invalidate, invalidateAll, size: () => store.size };
}
