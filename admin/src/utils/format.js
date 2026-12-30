import { t } from '@/composables/useI18n.js';

function pad2(value) {
  return String(value).padStart(2, '0');
}

/** 国际标准无歧义日期时间：YYYY-MM-DD HH:mm:ss（24 小时制） */
export function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  const yyyy = date.getFullYear();
  const mm = pad2(date.getMonth() + 1);
  const dd = pad2(date.getDate());
  const hh = pad2(date.getHours());
  const min = pad2(date.getMinutes());
  const ss = pad2(date.getSeconds());
  return `${yyyy}-${mm}-${dd} ${hh}:${min}:${ss}`;
}

/** 相对时间：仅用于列表的辅助信息（HH:mm / 昨天 / N 天前 / YYYY-MM-DD） */
export function formatRelative(value) {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';

  const now = new Date();
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const diff = startOfToday - date.getTime();

  if (diff <= 0) {
    return `${pad2(date.getHours())}:${pad2(date.getMinutes())}`;
  }
  if (diff <= 24 * 60 * 60 * 1000) return t('common.yesterday');
  if (diff <= 7 * 24 * 60 * 60 * 1000) {
    return t('common.daysAgo', { count: Math.floor(diff / (24 * 60 * 60 * 1000)) });
  }
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

/** 列表摘要：折叠空白并截断，避免超长文本撑破卡片 */
export function excerpt(value, max = 72) {
  const text = String(value || '').replace(/\s+/g, ' ').trim();
  return text.length > max ? `${text.slice(0, max)}…` : text;
}
