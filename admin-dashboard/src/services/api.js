const DEFAULT_API_BASE_URL = 'http://localhost:4000';

export function getApiBaseUrl() {
  return (import.meta.env.VITE_API_BASE_URL || DEFAULT_API_BASE_URL).replace(/\/+$/, '');
}

async function request(path, { method = 'GET', token = null, body = null, params = null } = {}) {
  const baseUrl = getApiBaseUrl();
  const url = new URL(`${baseUrl}${path}`);

  if (params) {
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && String(value).trim() !== '') {
        url.searchParams.set(key, String(value));
      }
    });
  }

  const headers = {
    'Content-Type': 'application/json'
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }

  const res = await fetch(url.toString(), {
    method,
    headers,
    ...(body ? { body: JSON.stringify(body) } : {})
  });

  const payload = await res.json().catch(() => ({}));
  if (!res.ok) {
    const message = payload?.error?.message || `HTTP ${res.status} error`;
    const err = new Error(message);
    err.status = res.status;
    err.code = payload?.error?.code;
    throw err;
  }

  return payload.data;
}

export const api = {
  getHealth: () => request('/api/health'),
  login: (email, password) =>
    request('/api/auth/login', { method: 'POST', body: { email, password } }),
  getMe: (token) => request('/api/auth/me', { token }),
  getDashboardStats: (token) => request('/api/admin/dashboard', { token }),
  getAlerts: (token, params) => request('/api/alerts', { token, params }),
  getAlertById: (token, id) => request(`/api/alerts/${encodeURIComponent(id)}`, { token }),
  acknowledgeAlert: (token, id, body) =>
    request(`/api/alerts/${encodeURIComponent(id)}/acknowledge`, {
      method: 'POST',
      token,
      body
    }),
  getDevices: (token) => request('/api/devices', { token }),
  getAreaAdmins: (token) => request('/api/admin/area-admins', { token }),
  createAreaAdmin: (token, body) =>
    request('/api/admin/area-admins', { method: 'POST', token, body }),
  updateAreaAdmin: (token, id, body) =>
    request(`/api/admin/area-admins/${encodeURIComponent(id)}`, {
      method: 'PATCH',
      token,
      body
    })
};
