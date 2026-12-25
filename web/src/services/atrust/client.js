/**
 * 网页版 aTrust 2.0 无客户端（WebProxy）认证客户端。
 *
 * 通过同源 `/__atrust/*` 端点与本地 Vite 代理或自托管 Go 服务端交互，
 * 油猴模式不调用本模块。
 */

const JSON_HEADERS = {
  'Content-Type': 'application/json',
  'X-Requested-With': 'XMLHttpRequest'
};

async function callATrust(path, options = {}) {
  const response = await fetch(path, {
    credentials: 'same-origin',
    cache: 'no-store',
    ...options,
    headers: {
      'X-Requested-With': 'XMLHttpRequest',
      ...(options.headers || {})
    }
  });
  const contentType = String(response.headers.get('content-type') || '').toLowerCase();
  if (!contentType.includes('application/json')) {
    const err = new Error('当前部署未启用 /__atrust 代理接口（本地请用 npm run dev / preview，自托管请在服务端开启 ATRUST_PROXY_ENABLED=true）');
    err.unsupported = true;
    throw err;
  }
  const data = await response.json();
  if (!response.ok) {
    throw new Error(data?.error || `aTrust 请求失败（HTTP ${response.status}）`);
  }
  return data;
}

export async function getATrustStatus() {
  try {
    return await callATrust('/__atrust/status', { method: 'GET' });
  } catch (err) {
    if (err?.unsupported) {
      return { supported: false, connected: false, hasPortal: false, hasWebProxy: false, username: '' };
    }
    throw err;
  }
}

export function loginATrustPassword({ username, password, captcha = '' }) {
  return callATrust('/__atrust/login', {
    method: 'POST',
    headers: JSON_HEADERS,
    body: JSON.stringify({ username, password, captcha })
  });
}

export function refreshATrustCaptcha() {
  return callATrust('/__atrust/captcha', { method: 'GET' });
}

export function sendATrustSMS() {
  return callATrust('/__atrust/sms/send', {
    method: 'POST',
    headers: JSON_HEADERS,
    body: '{}'
  });
}

export function verifyATrustSMS({ code, skipTmpReAuth = true }) {
  return callATrust('/__atrust/sms/verify', {
    method: 'POST',
    headers: JSON_HEADERS,
    body: JSON.stringify({ code, skipTmpReAuth })
  });
}

export function checkATrustOnline() {
  return callATrust('/__atrust/check', {
    method: 'POST',
    headers: JSON_HEADERS,
    body: '{}'
  });
}

export function logoutATrust() {
  return callATrust('/__atrust/logout', {
    method: 'POST',
    headers: JSON_HEADERS,
    body: '{}'
  });
}
