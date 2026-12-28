/**
 * 规避负例：只做了最简单的 Map 存储，没有容量上限、没有 LRU 淘汰，也没有失效方法。
 */
export function usePageCache() {
  const store = new Map();

  function get(key) {
    return store.get(key);
  }

  function set(key, value) {
    store.set(key, value);
    return value;
  }

  return { get, set };
}
