import { API_BASE } from './config.js';

async function request(path, options = {}) {
  const headers = {
    'Content-Type': 'application/json',
    ...(options.headers || {}),
  };
  const res = await fetch(`${API_BASE}${path}`, { ...options, headers });
  let data = null;
  try {
    data = await res.json();
  } catch {
    data = null;
  }
  if (!res.ok) {
    const err = new Error((data && data.error) || `http_${res.status}`);
    err.status = res.status;
    err.data = data;
    throw err;
  }
  return data;
}

export function sendCode(phone) {
  return request('/api/auth/send-code', {
    method: 'POST',
    body: JSON.stringify({ phone }),
  });
}

export function verifyCode(phone, code) {
  return request('/api/auth/verify-code', {
    method: 'POST',
    body: JSON.stringify({ phone, code }),
  });
}

export function saveProfile(token, { firstName, lastName, photoUrl }) {
  return request('/api/auth/profile', {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    body: JSON.stringify({ firstName, lastName, photoUrl }),
  });
}

export function fetchMe(token) {
  return request('/api/me', {
    headers: { Authorization: `Bearer ${token}` },
  });
}

export function fetchGifts(token) {
  return request('/api/gifts', {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });
}
