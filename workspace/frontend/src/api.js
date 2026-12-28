// 旧版 API 封装：没有 AbortSignal 透传，也没有统一错误体解析。
// TODO(21837): 支持请求取消（AbortController / signal）与 {error:{code,message}} 解析。

export async function fetchProducts(params = {}) {
  const qs = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') {
      qs.set(key, value);
    }
  }
  const query = qs.toString();
  const res = await fetch(`/api/products${query ? '?' + query : ''}`);
  if (!res.ok) {
    throw new Error('请求失败: ' + res.status);
  }
  return res.json();
}

export async function fetchStats() {
  const res = await fetch('/api/products/stats');
  if (!res.ok) {
    throw new Error('请求失败: ' + res.status);
  }
  return res.json();
}
