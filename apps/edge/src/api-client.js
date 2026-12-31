import { config } from './config.js';

class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

async function request(path, { method = 'GET', body, headers = {}, internal = false } = {}) {
  const res = await fetch(`${config.apiBase}${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(internal ? { 'X-Internal-Token': config.internalToken } : {}),
      ...headers,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  const text = await res.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = { message: text };
    }
  }
  if (!res.ok) {
    throw new ApiError(res.status, data?.message || `upstream ${res.status}`);
  }
  return data;
}

/** Calls the Spring Boot side with the internal shared secret. */
export const internal = {
  checkDuplicate: (ownerId, sha256) =>
    request(`/api/internal/images/check?ownerId=${ownerId}`, { method: 'POST', internal: true, body: { sha256 } }),
  createImage: (payload) => request('/api/internal/images', { method: 'POST', internal: true, body: payload }),
  quota: (ownerId) => request(`/api/internal/users/${ownerId}/quota`, { internal: true }),
  verifyToken: (token) => request('/api/internal/tokens/verify', { method: 'POST', internal: true, body: { token } }),
  access: (imageId) => request(`/api/internal/images/${imageId}/access`, { internal: true }),
  view: (imageId, meta) =>
    request(`/api/internal/images/${imageId}/view`, { method: 'POST', internal: true, body: meta }),
};

/** Calls the Spring Boot side on behalf of the signed-in user. */
export const userApi = {
  deleteImage: (token, id) => request(`/api/images/${id}`, { method: 'DELETE', headers: authHeader(token) }),
  batchDelete: (token, ids) =>
    request('/api/images/batch-delete', { method: 'POST', headers: authHeader(token), body: { ids } }),
  me: (token) => request('/api/auth/me', { headers: authHeader(token) }),
};

function authHeader(token) {
  return token ? { Authorization: `Bearer ${token}` } : {};
}

export { ApiError };
