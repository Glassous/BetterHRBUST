/**
 * GitHub Contributors 数据服务
 *
 * 实时从 GitHub REST API 聚合仓库贡献者（最多 10 页 × 100 条），
 * 过滤机器人账号、按 contributions 降序排列，并落地本地缓存（6 小时）
 * 以规避 GitHub 未认证接口 60 次/小时的限流。
 *
 * 依赖通过参数注入，便于 Node 单元测试直接 import 纯逻辑。
 */
import { storageGetItem, storageSetItem } from './storage.js';

export const CONTRIBUTORS_API_URL =
  'https://api.github.com/repos/Glassous/BetterHRBUST/contributors';
export const CONTRIBUTORS_PER_PAGE = 100;
export const CONTRIBUTORS_MAX_PAGES = 10;
export const CONTRIBUTORS_CACHE_KEY = 'better_hrbust_contributors_cache';
export const CONTRIBUTORS_CACHE_TTL = 6 * 60 * 60 * 1000;
export const CONTRIBUTORS_TIMEOUT_MS = 10 * 1000;

const DEFAULT_STORAGE = {
  getItem: storageGetItem,
  setItem: storageSetItem
};

/** 判断是否为机器人账号（type === 'Bot' 或 login 以 [bot] 结尾） */
export function isBotContributor(item) {
  if (!item || typeof item !== 'object') return false;
  if (typeof item.type === 'string' && item.type.trim().toLowerCase() === 'bot') return true;
  const login = typeof item.login === 'string' ? item.login.trim() : '';
  return /\[bot\]$/i.test(login);
}

/** 过滤机器人账号 */
export function filterBot(list) {
  if (!Array.isArray(list)) return [];
  return list.filter((item) => !isBotContributor(item));
}

/** 给头像 URL 追加 s 尺寸参数（已有 query 用 &，已有 s= 则替换） */
export function withAvatarSize(url, size = 96) {
  if (typeof url !== 'string' || !url) return '';
  if (/[?&]s=\d+/.test(url)) {
    return url.replace(/([?&])s=\d+/, `$1s=${size}`);
  }
  const separator = url.includes('?') ? '&' : '?';
  return `${url}${separator}s=${size}`;
}

function normalizeOne(item) {
  if (!item || typeof item !== 'object') return null;
  const login = typeof item.login === 'string' ? item.login.trim() : '';
  if (!login) return null;

  const rawAvatar =
    typeof item.avatar_url === 'string' && item.avatar_url
      ? item.avatar_url
      : typeof item.avatarUrl === 'string'
        ? item.avatarUrl
        : '';
  const avatarUrl = rawAvatar
    ? withAvatarSize(rawAvatar, 96)
    : `https://github.com/${encodeURIComponent(login)}.png?size=96`;

  const rawHtmlUrl =
    typeof item.html_url === 'string' && item.html_url
      ? item.html_url
      : typeof item.htmlUrl === 'string' && item.htmlUrl
        ? item.htmlUrl
        : '';
  const htmlUrl = rawHtmlUrl || `https://github.com/${encodeURIComponent(login)}`;

  const parsedCount = Number(item.contributions);
  const contributions = Number.isFinite(parsedCount) && parsedCount > 0 ? Math.floor(parsedCount) : 0;

  return {
    id: item.id ?? login,
    login,
    avatarUrl,
    htmlUrl,
    contributions
  };
}

/**
 * 归一化贡献者列表：过滤无效项与机器人、按 login 去重、按贡献数降序（并列按用户名排序）。
 * 兼容 GitHub 原始条目与缓存中的归一化条目。
 */
export function normalizeContributors(raw) {
  if (!Array.isArray(raw)) return [];
  const byLogin = new Map();
  for (const entry of filterBot(raw)) {
    const normalized = normalizeOne(entry);
    if (!normalized) continue;
    const key = normalized.login.toLowerCase();
    const existing = byLogin.get(key);
    if (!existing || normalized.contributions > existing.contributions) {
      byLogin.set(key, normalized);
    }
  }
  return [...byLogin.values()].sort((a, b) => {
    if (b.contributions !== a.contributions) return b.contributions - a.contributions;
    return a.login.localeCompare(b.login, 'en', { sensitivity: 'base' });
  });
}

/** 合并多页原始数据 */
export function mergePages(pages) {
  const flat = [];
  if (Array.isArray(pages)) {
    for (const page of pages) {
      if (Array.isArray(page)) flat.push(...page);
    }
  }
  return normalizeContributors(flat);
}

function readCache(storage) {
  try {
    const raw = storage?.getItem?.(CONTRIBUTORS_CACHE_KEY);
    if (typeof raw !== 'string' || !raw) return null;
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object') return null;
    if (typeof parsed.fetchedAt !== 'number' || !Number.isFinite(parsed.fetchedAt)) return null;
    if (!Array.isArray(parsed.contributors)) return null;
    return {
      fetchedAt: parsed.fetchedAt,
      contributors: normalizeContributors(parsed.contributors)
    };
  } catch {
    return null;
  }
}

function writeCache(storage, payload) {
  try {
    storage?.setItem?.(CONTRIBUTORS_CACHE_KEY, JSON.stringify(payload));
  } catch {
    // 存储失败不影响本次内存结果
  }
}

function isCacheFresh(cached, currentTime) {
  if (!cached) return false;
  const age = currentTime - cached.fetchedAt;
  return age >= 0 && age < CONTRIBUTORS_CACHE_TTL;
}

async function fetchContributorPage(page, fetchImpl, timeoutMs) {
  const url = `${CONTRIBUTORS_API_URL}?per_page=${CONTRIBUTORS_PER_PAGE}&page=${page}`;
  const controller = typeof AbortController === 'function' ? new AbortController() : null;
  let timer = null;
  if (controller && timeoutMs > 0) {
    timer = setTimeout(() => controller.abort(), timeoutMs);
  }
  try {
    const response = await fetchImpl(url, {
      method: 'GET',
      headers: {
        Accept: 'application/vnd.github+json',
        'X-GitHub-Api-Version': '2022-11-28'
      },
      signal: controller ? controller.signal : undefined
    });
    if (!response || !response.ok) {
      const status = response?.status;
      throw new Error(`GitHub API 请求失败${status ? `（${status}）` : ''}`);
    }
    const data = await response.json();
    if (!Array.isArray(data)) {
      throw new Error('GitHub API 返回数据格式异常');
    }
    return data;
  } catch (error) {
    if (error?.name === 'AbortError') {
      throw new Error('GitHub API 请求超时');
    }
    throw error;
  } finally {
    if (timer) clearTimeout(timer);
  }
}

/**
 * 加载贡献者列表。
 *
 * - 缓存未过期且未强制刷新：直接返回缓存，不发起请求；
 * - 请求成功：聚合分页、过滤机器人、排序并写入缓存；
 * - 请求失败：若存在缓存（无论是否过期）则回退返回缓存并标注 stale=true；
 * - 无缓存且请求失败：抛出错误。
 *
 * @returns {Promise<{ contributors: Array, fromCache: boolean, stale: boolean, fetchedAt?: number }>}
 */
export async function loadContributors(options = {}) {
  const {
    force = false,
    fetchImpl = typeof fetch === 'function' ? fetch : null,
    storage = DEFAULT_STORAGE,
    now = () => Date.now(),
    timeoutMs = CONTRIBUTORS_TIMEOUT_MS
  } = options;

  const cached = readCache(storage);
  if (!force && isCacheFresh(cached, now())) {
    return {
      contributors: cached.contributors,
      fromCache: true,
      stale: false,
      fetchedAt: cached.fetchedAt
    };
  }

  try {
    if (typeof fetchImpl !== 'function') {
      throw new Error('当前环境不支持网络请求');
    }
    const pages = [];
    for (let page = 1; page <= CONTRIBUTORS_MAX_PAGES; page += 1) {
      const pageData = await fetchContributorPage(page, fetchImpl, timeoutMs);
      pages.push(pageData);
      if (pageData.length < CONTRIBUTORS_PER_PAGE) break;
    }
    const contributors = mergePages(pages);
    const fetchedAt = now();
    writeCache(storage, { fetchedAt, contributors });
    return {
      contributors,
      fromCache: false,
      stale: false,
      fetchedAt
    };
  } catch (error) {
    if (cached) {
      return {
        contributors: cached.contributors,
        fromCache: true,
        stale: true,
        fetchedAt: cached.fetchedAt,
        error
      };
    }
    throw error;
  }
}
