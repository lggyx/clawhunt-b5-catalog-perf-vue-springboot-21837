const API_BASE = '/api';

export class ApiError extends Error {
  constructor(code, message, status) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.status = status;
  }
}

async function request(path, { signal, ...options } = {}) {
  const res = await fetch(API_BASE + path, {
    headers: { 'Content-Type': 'application/json' },
    signal,
    ...options
  });
  let body = null;
  try {
    body = await res.json();
  } catch (e) {
    body = null;
  }
  if (!res.ok) {
    const err = (body && body.error) || {};
    throw new ApiError(
      err.code || 'INTERNAL_ERROR',
      err.message || `请求失败（HTTP ${res.status}）`,
      res.status
    );
  }
  return body;
}

export function fetchProducts(params = {}, { signal } = {}) {
  const qs = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') {
      qs.set(key, value);
    }
  }
  const query = qs.toString();
  return request(`/products${query ? '?' + query : ''}`, { signal });
}

export function fetchProductDetail(id, { signal } = {}) {
  return request(`/products/${encodeURIComponent(id)}`, { signal });
}

export function fetchStats({ signal } = {}) {
  return request('/products/stats', { signal });
}

export function updateProduct(id, payload, { signal } = {}) {
  return request(`/products/${encodeURIComponent(id)}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
    signal
  });
}
