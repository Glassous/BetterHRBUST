import { TAB_TITLES } from './tabTitles.js';
import { isUserscript } from './platform.js';

export const DEFAULT_TAB = 'dashboard';
const VALID_TABS = new Set(Object.keys(TAB_TITLES));

function getBaseUrl() {
  try {
    return import.meta?.env?.BASE_URL || '/';
  } catch {
    return '/';
  }
}

export function normalizeBase(base = '/') {
  const trimmed = String(base || '/').trim();
  if (!trimmed || trimmed === '/') return '';
  return `/${trimmed.replace(/^\/+|\/+$/g, '')}`;
}

export function isValidTab(tab) {
  return typeof tab === 'string' && VALID_TABS.has(tab);
}

/**
 * 从 URL pathname 解析对应的页面 tabId。
 * `/` 与 `/dashboard` 均映射到 `dashboard`；未知路径回退 `dashboard`。
 */
export function parseTabFromPath(pathname, base = getBaseUrl()) {
  const normalizedBase = normalizeBase(base);
  let rel = String(pathname || '/');
  if (normalizedBase && (rel === normalizedBase || rel.startsWith(`${normalizedBase}/`))) {
    rel = rel.slice(normalizedBase.length) || '/';
  }
  const segment = rel.replace(/^\/+|\/+$/g, '');
  if (!segment || segment === DEFAULT_TAB) return DEFAULT_TAB;
  return VALID_TABS.has(segment) ? segment : DEFAULT_TAB;
}

/**
 * 将页面 tabId 转换为浏览器地址栏路径。
 */
export function pathForTab(tab, base = getBaseUrl()) {
  const normalizedBase = normalizeBase(base);
  const target = isValidTab(tab) ? tab : DEFAULT_TAB;
  if (target === DEFAULT_TAB) {
    return normalizedBase ? `${normalizedBase}/` : '/';
  }
  return `${normalizedBase}/${target}`;
}

export function syncBrowserUrl(tab, { replace = false } = {}) {
  if (isUserscript || typeof window === 'undefined' || !window.history) return;
  const targetPath = pathForTab(tab);
  if (window.location?.pathname === targetPath) return;
  const method = replace ? 'replaceState' : 'pushState';
  window.history[method]({ tab: isValidTab(tab) ? tab : DEFAULT_TAB }, '', targetPath);
}

export function resolveInitialTab() {
  if (isUserscript || typeof window === 'undefined' || !window.location) {
    return DEFAULT_TAB;
  }
  const tab = parseTabFromPath(window.location.pathname);
  const expectedPath = pathForTab(tab);
  if (window.location.pathname !== expectedPath) {
    syncBrowserUrl(tab, { replace: true });
  }
  return tab;
}

export function subscribeRouteChange(onTabChange) {
  if (isUserscript || typeof window === 'undefined' || typeof window.addEventListener !== 'function') {
    return () => {};
  }
  const handlePopState = () => {
    const tab = parseTabFromPath(window.location?.pathname);
    onTabChange(tab);
  };
  window.addEventListener('popstate', handlePopState);
  return () => window.removeEventListener('popstate', handlePopState);
}
