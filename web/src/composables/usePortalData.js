/**
 * 门户页数据编排
 *
 * 一个页面铺开全部栏目，所以每个块独立加载、独立失败：
 * 公告失败不影响新闻，资料下载失败不影响制度卡片。
 */

import { reactive, computed } from 'vue';
import {
  getColumn,
  getColumnPage,
  searchPortal,
  clearPortalCache,
  getPortalUpdatedAt
} from '@/services/portal/api.js';
import { PORTAL_COLUMNS, PORTAL_PAGES, DOWNLOAD_GROUPS, USEFUL_ARTICLES } from '@/services/portal/columns.js';

function createBlock() {
  return { loading: false, error: '', data: null };
}

const state = reactive({
  ready: false,
  refreshing: false,
  updatedAt: 0,
  notices: createBlock(),
  news: createBlock(),
  hot: createBlock(),
  downloads: createBlock(),
  pages: {},
  achievements: createBlock(),
  innovation: createBlock(),
  useful: USEFUL_ARTICLES,
  search: { keyword: '', loading: false, error: '', items: [] }
});

async function fill(block, loader) {
  block.loading = true;
  block.error = '';
  try {
    block.data = await loader();
  } catch (error) {
    block.error = error?.message || '加载失败，请稍后重试';
    block.data = null;
  } finally {
    block.loading = false;
  }
}

/** 资料下载：一次取聚合栏目，再按子栏目分组，避免 11 次请求 */
function groupDownloads(parsed) {
  const groups = DOWNLOAD_GROUPS.map((group) => ({ ...group, items: [] }));
  const byId = new Map(groups.map((group) => [group.id, group]));
  for (const item of parsed?.items || []) {
    const target = byId.get(Number(item.columnId)) || groups[groups.length - 1];
    if (target.items.length < 6) target.items.push(item);
  }
  return groups.filter((group) => group.items.length > 0);
}

async function loadAll() {
  if (state.refreshing) return;
  state.refreshing = true;
  const tasks = [
    fill(state.notices, () => getColumn(PORTAL_COLUMNS.notices.id, { per: PORTAL_COLUMNS.notices.per })),
    fill(state.news, () => getColumn(PORTAL_COLUMNS.news.id, { per: PORTAL_COLUMNS.news.per })),
    fill(state.hot, () => getColumn(PORTAL_COLUMNS.hot.id, { per: PORTAL_COLUMNS.hot.per })),
    fill(state.downloads, async () => groupDownloads(await getColumn(344, { per: 80 }))),
    fill(state.achievements, () =>
      getColumn(PORTAL_COLUMNS.achievements.id, { per: PORTAL_COLUMNS.achievements.per })
    ),
    fill(state.innovation, () =>
      getColumn(PORTAL_COLUMNS.innovation.id, { per: PORTAL_COLUMNS.innovation.per })
    )
  ];

  for (const page of PORTAL_PAGES) {
    state.pages[page.key] = state.pages[page.key] || createBlock();
    tasks.push(
      fill(state.pages[page.key], async () => {
        const parsed = await getColumnPage(page.columnId);
        return {
          items: (parsed.items || []).slice(0, 5),
          article: parsed.article || null
        };
      })
    );
  }

  await Promise.allSettled(tasks);
  state.updatedAt = getPortalUpdatedAt();
  state.ready = true;
  state.refreshing = false;
}

async function refresh() {
  if (state.refreshing) return;
  clearPortalCache();
  await loadAll();
}

async function runSearch(keyword, columnId = 354) {
  const text = String(keyword || '').trim();
  state.search.keyword = text;
  state.search.error = '';
  if (!text) {
    state.search.items = [];
    return;
  }
  state.search.loading = true;
  try {
    state.search.items = await searchPortal(text, columnId);
  } catch (error) {
    state.search.items = [];
    state.search.error = error?.message || '搜索失败，请稍后重试';
  } finally {
    state.search.loading = false;
  }
}

function clearSearch() {
  state.search.keyword = '';
  state.search.items = [];
  state.search.error = '';
}

export function usePortalData() {
  return {
    state,
    updatedText: computed(() => {
      if (!state.updatedAt) return '尚未更新';
      return new Date(state.updatedAt).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' });
    }),
    downloadGroups: computed(() => state.downloads.data || []),
    pages: computed(() => PORTAL_PAGES.map((page) => ({ ...page, block: state.pages[page.key] }))),
    loadAll,
    refresh,
    runSearch,
    clearSearch
  };
}
