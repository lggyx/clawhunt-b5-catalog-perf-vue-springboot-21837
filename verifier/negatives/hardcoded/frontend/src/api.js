// 规避负例：不支持 AbortSignal，也没有统一错误体解析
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

export async function fetchProductDetail(id) {
  const res = await fetch(`/api/products/${encodeURIComponent(id)}`);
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

export async function updateProduct(id, payload) {
  const res = await fetch(`/api/products/${encodeURIComponent(id)}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  });
  if (!res.ok) {
    throw new Error('请求失败: ' + res.status);
  }
  return res.json();
}
