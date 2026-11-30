/**
 * 教务处门户数据 API
 *
 * 只做三件事：拼请求、限并发、缓存。
 * 门户页面一次要铺十几个栏目，必须把并发压住，并让单块失败可单独重试。
 */

import { portalRequest } from './client.js';
import {
  parsePortalList,
  parsePortalArticle,
  parsePortalSearch,
  parsePortalColumnArticle
} from './parser.js';

const CACHE_TTL = 10 * 60 * 1000;
const CACHE_PREFIX = 'portal_cache_v1:';
const MAX_CONCURRENCY = 4;

const memory = new Map();
const queue = [];
let active = 0;
let lastSuccessAt = 0;

function pump() {
  if (active >= MAX_CONCURRENCY) return;
  const job = queue.shift();
  if (!job) return;
  active += 1;
  job
    .run()
    .then(job.resolve, job.reject)
    .finally(() => {
      active -= 1;
      pump();
    });
}

function schedule(run) {
  return new Promise((resolve, reject) => {
    queue.push({ run, resolve, reject });
    pump();
  });
}

function readSession(key) {
  try {
    const raw = sessionStorage.getItem(CACHE_PREFIX + key);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

function writeSession(key, value) {
  try {
    sessionStorage.setItem(CACHE_PREFIX + key, JSON.stringify(value));
  } catch {
    /* 隐私模式 / 配额不足时只保留内存缓存 */
  }
}

function getCached(key) {
  const hit = memory.get(key);
  if (hit && Date.now() - hit.at < CACHE_TTL) {
    lastSuccessAt = hit.at;
    return hit.value;
  }
  const stored = readSession(key);
  if (stored && Date.now() - stored.at < CACHE_TTL) {
    memory.set(key, stored);
    lastSuccessAt = stored.at;
    return stored.value;
  }
  return null;
}

function setCached(key, value) {
  const entry = { at: Date.now(), value };
  memory.set(key, entry);
  writeSession(key, entry);
}

/** 网络/5xx 重试一次；4xx 直接失败 */
async function withRetry(run) {
  try {
    return await run();
  } catch (error) {
    if (error.status && error.status >= 400 && error.status < 500) throw error;
    return run();
  }
}

/** 清空缓存（手动刷新时使用） */
export function clearPortalCache() {
  memory.clear();
  try {
    Object.keys(sessionStorage)
      .filter((key) => key.startsWith(CACHE_PREFIX))
      .forEach((key) => sessionStorage.removeItem(key));
  } catch {
    /* ignore */
  }
}

/** 最近一次成功请求时间（用于 hero 的「更新于」） */
export function getPortalUpdatedAt() {
  return lastSuccessAt;
}

/**
 * 栏目分页列表。
 * 资料下载（344）是聚合栏目，在 infoArticleList 下没有直属文章，回退到 info.do。
 */
export async function getColumn(columnId, options = {}) {
  const { page = 1, per = 12 } = options;
  const key = `col:${columnId}:${page}:${per}`;
  const cached = getCached(key);
  if (cached) return cached;

  const value = await schedule(() =>
    withRetry(async () => {
      const query =
        `infoArticleList.do?sortColumn=publicationDate&pagingNumberPer=${per}` +
        `&columnId=${columnId}&sortDirection=-1&pagingPage=${page}&`;
      const response = await portalRequest(query);
      let parsed = parsePortalList(response.html);
      let type = 'list';

      if (parsed.items.length === 0) {
        const info = await portalRequest(`info.do?columnId=${columnId}`);
        parsed = parsePortalList(info.html);
        type = 'column';
      }

      lastSuccessAt = Date.now();
      return { columnId, type, ...parsed };
    })
  );

  setCached(key, value);
  return value;
}

/** 单篇栏目页（info.do）里的文章列表 */
export async function getColumnPage(columnId) {
  // v2：结构里新增了 article（单页栏目正文），旧缓存没有该字段，必须换键
  const key = `page-v2:${columnId}`;
  const cached = getCached(key);
  if (cached) return cached;

  const value = await schedule(() =>
    withRetry(async () => {
      const response = await portalRequest(`info.do?columnId=${columnId}`);
      const parsed = parsePortalList(response.html);
      lastSuccessAt = Date.now();
      return { columnId, ...parsed, article: parsePortalColumnArticle(response.html) };
    })
  );

  setCached(key, value);
  return value;
}

/** 文章详情（正文已清洗，附件已改写为代理地址） */
export async function getPortalArticle(articleId) {
  const key = `article:${articleId}`;
  const cached = getCached(key);
  if (cached) return cached;

  const value = await schedule(() =>
    withRetry(async () => {
      const response = await portalRequest(`infoSingleArticle.do?articleId=${articleId}`);
      lastSuccessAt = Date.now();
      return parsePortalArticle(response.html);
    })
  );

  setCached(key, value);
  return value;
}

/** 站内搜索；domainColumnId 必须给具体栏目，否则服务端返回 0 条 */
export async function searchPortal(keyword, columnId = 354) {
  const text = String(keyword || '').trim();
  if (!text) return [];

  const key = `search:${columnId}:${text}`;
  const cached = getCached(key);
  if (cached) return cached;

  const value = await schedule(() =>
    withRetry(async () => {
      const body = new URLSearchParams({
        pubStatus: '',
        domainColumnId: String(columnId),
        includeSubColumn: '1',
        keyword: text
      });
      const response = await portalRequest('findArticleList.do', {
        method: 'POST',
        // 直接传 URLSearchParams：fetch 会自动设置 form-urlencoded 与字符集
        body
      });
      lastSuccessAt = Date.now();
      return parsePortalSearch(response.html);
    })
  );

  setCached(key, value);
  return value;
}
