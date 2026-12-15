/**
 * 概览页自定义：纯逻辑工具（无 Vue / DOM / 路径别名依赖，可被 Node 测试直接 import）
 *
 * 卡片 id 顺序保持语义稳定：
 *   gpa, semester, exam, program, audit, tools, portal, classroom, process, notice
 * 顶部区组件 id：greeting, courses
 */

export const DASHBOARD_CARD_IDS = Object.freeze([
  'gpa',
  'semester',
  'exam',
  'program',
  'audit',
  'tools',
  'portal',
  'classroom',
  'process',
  'notice'
]);

export const DASHBOARD_HEADER_IDS = Object.freeze(['greeting', 'courses']);

export const DASHBOARD_CARD_WEIGHTS = Object.freeze({
  gpa: 1.8,
  semester: 1.5,
  exam: 1.35,
  program: 1.45,
  audit: 1.5,
  tools: 1.5,
  portal: 1.15,
  classroom: 1.15,
  process: 1.15,
  notice: 1.6
});

export const DASHBOARD_CARD_LABELS = Object.freeze({
  gpa: '总 GPA',
  semester: '学期进度',
  exam: '近期考试',
  program: '培养方案',
  audit: '学业口径',
  tools: '教务工具',
  portal: '教务动态',
  classroom: '空教室',
  process: '教学进程',
  notice: '最新通知'
});

export const DASHBOARD_HEADER_LABELS = Object.freeze({
  greeting: '顶部概览文字',
  courses: '课程表预告'
});

export const DASHBOARD_STORAGE_KEYS = Object.freeze({
  order: 'better_hrbust_dashboard_card_order',
  hidden: 'better_hrbust_dashboard_hidden_items',
  extra: 'better_hrbust_dashboard_header_extra_height',
  cover: 'better_hrbust_dashboard_cover',
  coverCrop: 'better_hrbust_dashboard_cover_crop',
  coverSeed: 'better_hrbust_dashboard_cover_seed',
  coverTransparent: 'better_hrbust_dashboard_cover_transparent',
  coverKind: 'better_hrbust_dashboard_cover_kind',
  coverPlayback: 'better_hrbust_dashboard_cover_playback',
  monet: 'better_hrbust_dashboard_monet_enabled'
});

export const DASHBOARD_MIN_EXTRA = 0;
export const DASHBOARD_MAX_EXTRA = 112;
export const DASHBOARD_LIBRARY_PEEK_HEIGHT = 64;

const CARD_ID_SET = new Set(DASHBOARD_CARD_IDS);
const HEADER_ID_SET = new Set(DASHBOARD_HEADER_IDS);
const ALL_ITEM_KEYS = new Set([...DASHBOARD_HEADER_IDS, ...DASHBOARD_CARD_IDS]);

function splitTokens(raw) {
  if (Array.isArray(raw)) return raw.map(v => String(v ?? '').trim()).filter(Boolean);
  if (typeof raw !== 'string') return [];
  const text = raw.trim();
  if (!text) return [];
  if (text.startsWith('[')) {
    try {
      const parsed = JSON.parse(text);
      if (Array.isArray(parsed)) {
        return parsed.map(v => String(v ?? '').trim()).filter(Boolean);
      }
    } catch {
      // 非法 JSON 走逗号分隔兜底
    }
  }
  return text.split(',').map(token => token.trim()).filter(Boolean);
}

/**
 * 解析持久化卡片顺序：
 * - 保留合法且不重复的顺序；
 * - 忽略未知 key；
 * - 缺失的卡片按默认顺序追加到末尾；
 * - 解析失败安全回退默认顺序。
 */
export function parseCardOrder(raw) {
  const tokens = splitTokens(raw);
  if (!tokens.length) return [...DASHBOARD_CARD_IDS];
  const result = [];
  const seen = new Set();
  for (const token of tokens) {
    if (CARD_ID_SET.has(token) && !seen.has(token)) {
      seen.add(token);
      result.push(token);
    }
  }
  for (const id of DASHBOARD_CARD_IDS) {
    if (!seen.has(id)) {
      seen.add(id);
      result.push(id);
    }
  }
  return result;
}

export function serializeCardOrder(order) {
  const source = Array.isArray(order) ? order : [];
  const seen = new Set();
  const out = [];
  for (const id of source) {
    if (CARD_ID_SET.has(id) && !seen.has(id)) {
      seen.add(id);
      out.push(id);
    }
  }
  return out.join(',');
}

/**
 * 将 fromKey 移动到 toKey 所在位置（返回新列表；任一键无效或相同时返回原列表）。
 */
export function moveByKey(order, fromKey, toKey) {
  if (!Array.isArray(order) || fromKey === toKey) return order;
  const fromIdx = order.indexOf(fromKey);
  const toIdx = order.indexOf(toKey);
  if (fromIdx < 0 || toIdx < 0 || fromIdx === toIdx) return order;
  const next = order.slice();
  const [moved] = next.splice(fromIdx, 1);
  next.splice(toIdx, 0, moved);
  return next;
}

/** 将指定卡片移至顺序末尾。 */
export function moveToEnd(order, cardId) {
  if (!Array.isArray(order)) return order;
  const next = order.filter(id => id !== cardId);
  next.push(cardId);
  return next;
}

/**
 * 将 cardId 插入到当前可见卡片列表中的 targetVisibleIndex 位置对应的完整顺序中。
 * 隐藏卡片保留在原相对位置，不参与可见索引。
 */
export function moveToVisibleIndex(order, cardId, visibleCardsWithoutCard, targetVisibleIndex) {
  if (!Array.isArray(order)) return order;
  const without = order.filter(id => id !== cardId);
  const visible = Array.isArray(visibleCardsWithoutCard) ? visibleCardsWithoutCard : [];
  if (!visible.length) {
    without.unshift(cardId);
    return without;
  }
  const rawIndex = Number.isFinite(Number(targetVisibleIndex)) ? Math.trunc(Number(targetVisibleIndex)) : 0;
  const clamped = Math.min(Math.max(rawIndex, 0), visible.length);
  let insertIndex;
  if (clamped >= visible.length) {
    const lastVisible = visible[visible.length - 1];
    const idx = without.indexOf(lastVisible);
    insertIndex = idx >= 0 ? idx + 1 : without.length;
  } else {
    const anchor = visible[clamped];
    const idx = without.indexOf(anchor);
    insertIndex = idx >= 0 ? idx : without.length;
  }
  const bounded = Math.min(Math.max(insertIndex, 0), without.length);
  without.splice(bounded, 0, cardId);
  return without;
}

/** 解析已移除组件集合（顶部组件 + 卡片），忽略未知 key 并去重。 */
export function parseHiddenItems(raw) {
  const result = new Set();
  for (const token of splitTokens(raw)) {
    if (ALL_ITEM_KEYS.has(token)) result.add(token);
  }
  return result;
}

export function serializeHiddenItems(hidden) {
  const source = hidden instanceof Set ? [...hidden] : Array.isArray(hidden) ? hidden : [];
  const set = new Set();
  for (const token of source) {
    const key = String(token ?? '').trim();
    if (ALL_ITEM_KEYS.has(key)) set.add(key);
  }
  if (!set.size) return '';
  // 固定输出顺序：顶部组件在前，卡片按默认顺序，保证持久化字符串稳定
  const out = [];
  for (const id of DASHBOARD_HEADER_IDS) {
    if (set.has(id)) out.push(id);
  }
  for (const id of DASHBOARD_CARD_IDS) {
    if (set.has(id)) out.push(id);
  }
  return out.join(',');
}

export function isHeaderVisible(hidden, headerId) {
  if (!HEADER_ID_SET.has(headerId)) return true;
  const set = hidden instanceof Set ? hidden : parseHiddenItems(hidden);
  return !set.has(headerId);
}

export function isCardVisible(hidden, cardId) {
  if (!CARD_ID_SET.has(cardId)) return true;
  const set = hidden instanceof Set ? hidden : parseHiddenItems(hidden);
  return !set.has(cardId);
}

/**
 * 按确定顺序返回已移除组件列表（顶部组件在前，卡片按默认顺序在后）。
 * 返回对象：{ type: 'header' | 'card', id, key }
 */
export function removedLibraryItems(hidden) {
  const set = hidden instanceof Set ? hidden : parseHiddenItems(hidden);
  if (!set.size) return [];
  const result = [];
  for (const id of DASHBOARD_HEADER_IDS) {
    if (set.has(id)) result.push({ type: 'header', id, key: id });
  }
  for (const id of DASHBOARD_CARD_IDS) {
    if (set.has(id)) result.push({ type: 'card', id, key: id });
  }
  return result;
}

/** 按视口高度计算顶部额外高度上限（px）。 */
export function maxExtraForViewport(viewportHeight) {
  const height = Number(viewportHeight);
  if (!Number.isFinite(height) || height <= 0) return DASHBOARD_MAX_EXTRA;
  const cap = Math.max(48, height * 0.14);
  return Math.min(DASHBOARD_MAX_EXTRA, cap);
}

export function clampExtraHeight(value, maxExtra = DASHBOARD_MAX_EXTRA) {
  const upper = Number.isFinite(Number(maxExtra)) ? Math.max(DASHBOARD_MIN_EXTRA, Number(maxExtra)) : DASHBOARD_MAX_EXTRA;
  const num = Number(value);
  if (!Number.isFinite(num)) return DASHBOARD_MIN_EXTRA;
  return Math.min(upper, Math.max(DASHBOARD_MIN_EXTRA, num));
}

export function parseHeaderExtra(raw, maxExtra = DASHBOARD_MAX_EXTRA) {
  if (raw === null || raw === undefined || raw === '') return DASHBOARD_MIN_EXTRA;
  const num = Number(raw);
  if (!Number.isFinite(num)) return DASHBOARD_MIN_EXTRA;
  return clampExtraHeight(num, maxExtra);
}

export function serializeHeaderExtra(value, maxExtra = DASHBOARD_MAX_EXTRA) {
  const rounded = Math.round(clampExtraHeight(value, maxExtra) * 10) / 10;
  return String(rounded);
}

/** 拖动越界时的轻量橡皮筋阻尼（仅视觉反馈）。 */
export function withRubberBand(rawExtra, maxExtra = DASHBOARD_MAX_EXTRA, maxOvershoot = 18) {
  const upper = Math.max(DASHBOARD_MIN_EXTRA, Number.isFinite(Number(maxExtra)) ? Number(maxExtra) : DASHBOARD_MAX_EXTRA);
  const num = Number(rawExtra);
  if (!Number.isFinite(num)) return DASHBOARD_MIN_EXTRA;
  const overshoot = Math.max(0, Number(maxOvershoot) || 0);
  if (num < DASHBOARD_MIN_EXTRA) {
    const over = DASHBOARD_MIN_EXTRA - num;
    return DASHBOARD_MIN_EXTRA - overshoot * (1 - 1 / (1 + over / (overshoot * 2.2 || 1)));
  }
  if (num > upper) {
    const over = num - upper;
    return upper + overshoot * (1 - 1 / (1 + over / (overshoot * 2.2 || 1)));
  }
  return num;
}

export function isExtraOutOfBounds(value, maxExtra = DASHBOARD_MAX_EXTRA) {
  const num = Number(value);
  if (!Number.isFinite(num)) return true;
  const upper = Math.max(DASHBOARD_MIN_EXTRA, Number(maxExtra) || DASHBOARD_MAX_EXTRA);
  return num < DASHBOARD_MIN_EXTRA - 0.5 || num > upper + 0.5;
}

export function roughlyEqual(a, b) {
  return Math.abs(Number(a) - Number(b)) < 0.25;
}

/**
 * 一次性解析布局快照，解析失败安全回退默认值。
 */
export function parseLayoutSnapshot({ order, hidden, extra, maxExtra = DASHBOARD_MAX_EXTRA } = {}) {
  return {
    order: parseCardOrder(order),
    hidden: parseHiddenItems(hidden),
    extra: parseHeaderExtra(extra, maxExtra)
  };
}

/**
 * 拖拽靠近滚动容器上下边缘时的连续自动滚动速度（px / 帧 @60fps）。
 * - 中段返回 0；
 * - 顶部触发区返回负值，越靠近/越过顶部越快；
 * - 底部触发区返回正值，越靠近底部越快；
 * - bottomInset 用于把组件库所在区域纳入底部触发区（拖到组件库上仍会加速滚动）；
 * - 在触发边界处速度连续从 0 开始增长。
 */
export function computeAutoScrollVelocity({
  y,
  top,
  bottom,
  edge = 96,
  bottomInset = 0,
  maxSpeed = 28
} = {}) {
  const py = Number(y);
  const topEdge = Number(top);
  const bottomEdge = Number(bottom);
  if (![py, topEdge, bottomEdge].every(Number.isFinite)) return 0;
  if (bottomEdge <= topEdge) return 0;
  const safeEdge = Math.max(1, Number(edge) || 96);
  const inset = Math.max(0, Number(bottomInset) || 0);
  const max = Math.max(0, Number(maxSpeed) || 0);
  if (max <= 0) return 0;

  const topTrigger = topEdge + safeEdge;
  if (py < topTrigger) {
    const ratio = Math.min(1.6, Math.max(0, (topTrigger - py) / safeEdge));
    return -(max * ratio * ratio);
  }

  const bottomTrigger = bottomEdge - inset - safeEdge;
  if (py > bottomTrigger) {
    const span = Math.max(safeEdge, safeEdge + inset);
    const ratio = Math.min(1.6, Math.max(0, (py - bottomTrigger) / span));
    return max * ratio * ratio;
  }

  return 0;
}
