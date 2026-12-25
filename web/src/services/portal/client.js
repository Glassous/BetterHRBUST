/**
 * 教务处门户 HTTP 客户端
 *
 * 与 academic/client.js 刻意隔离：
 *   · 只允许 /homepage 前缀，避免被当成通用代理；
 *   · 不读取登录态、不触发任何 academic 请求；
 *   · 门户是 UTF-8，仍需按响应头兜底 GBK；
 *   · 服务端 URL 重写会产生 `;jsessionid=`，请求前统一剥离。
 */

import { getAcademicBase } from '../academic/client.js';

const BASE_PREFIX = '/homepage/';
const TIMEOUT_MS = 25000;
const PROXY_BASE_HEADER = 'x-betterhrbust-academic-base';

function looksLikeATrustPortalShell(html) {
  const lower = String(html || '').toLowerCase();
  return lower.includes('shortcut_main.js') || lower.includes('shortcut_api.js');
}

/**
 * 把栏目/文章路径归一化为同源代理路径。
 * 接受 `homepage/info.do?...` 与 `info.do?...` 两种写法。
 */
export function resolvePortalPath(path) {
  let clean = String(path || '').trim();
  clean = clean.replace(/^https?:\/\/[^/]+\//i, '');
  clean = clean.replace(/;jsessionid=[^?&#]*/gi, '');
  clean = clean.replace(/^\/+/, '');

  if (/^(academic|api)\//i.test(clean)) {
    throw new Error('门户客户端只允许请求 /homepage 路径');
  }
  if (clean.startsWith('homepage/')) clean = clean.slice('homepage/'.length);
  if (!clean || clean.startsWith('..') || clean.includes('://')) {
    throw new Error('门户请求路径不合法');
  }
  return BASE_PREFIX + clean;
}

/** 按响应头 charset 解码，默认 UTF-8 */
async function decodePortalResponse(response) {
  const buffer = await response.arrayBuffer();
  const contentType = String(response.headers.get('content-type') || '').toLowerCase();
  const declared = contentType.match(/charset=["']?([a-z0-9_-]+)/i)?.[1];
  const charset = declared && /gbk|gb2312|gb18030/i.test(declared) ? 'gbk' : 'utf-8';
  try {
    return new TextDecoder(charset, { fatal: true }).decode(buffer);
  } catch {
    return new TextDecoder(charset === 'utf-8' ? 'gbk' : 'utf-8').decode(buffer);
  }
}

/**
 * 执行一次门户请求。
 * @param {string} path 相对路径，如 `infoArticleList.do?columnId=354`
 * @param {{method?:string, body?:URLSearchParams|string, timeout?:number}} [options]
 * @returns {Promise<{status:number, html:string, url:string}>}
 */
export async function portalRequest(path, options = {}) {
  const url = resolvePortalPath(path);
  const { method = 'GET', body = null, timeout = TIMEOUT_MS } = options;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeout);

  const headers = {
    Accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8'
  };
  const customBase = getAcademicBase();
  if (customBase) {
    headers[PROXY_BASE_HEADER] = customBase;
  }

  let response;
  try {
    response = await fetch(url, {
      method,
      body,
      credentials: 'same-origin',
      cache: 'no-store',
      redirect: 'follow',
      signal: controller.signal,
      headers
    });
  } catch (error) {
    if (error.name === 'AbortError') throw new Error('门户请求超时，请稍后重试', { cause: error });
    throw new Error('无法连接教务处门户，请检查网络后重试', { cause: error });
  } finally {
    clearTimeout(timer);
  }

  if (response.status === 511 || response.headers.get('x-betterhrbust-vpn-expired') === '1') {
    const error = new Error('校园 VPN（aTrust）未连接或会话已过期，请先连接 aTrust');
    error.isVpnExpired = true;
    error.status = 511;
    throw error;
  }

  if (!response.ok) {
    const error = new Error(`门户请求失败（HTTP ${response.status}）`);
    error.status = response.status;
    throw error;
  }

  const html = await decodePortalResponse(response);
  if (looksLikeATrustPortalShell(html)) {
    const error = new Error('校园 VPN（aTrust）未连接或会话已过期，请先连接 aTrust');
    error.isVpnExpired = true;
    error.status = 511;
    throw error;
  }
  return { status: response.status, html, url: response.url || url };
}
