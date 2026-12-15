import { ref } from 'vue';
import { storageGetItem, storageRemoveItem, storageSetItem } from '@/services/storage.js';
import { DASHBOARD_STORAGE_KEYS } from '@/utils/dashboardCustomization.js';
import {
  DEFAULT_COVER_CROP,
  normalizeCoverCrop,
  parseCoverCrop,
  serializeCoverCrop
} from '@/utils/dashboardCover.js';

function normalizeSeed(raw) {
  if (typeof raw !== 'string') return '';
  const text = raw.trim().toLowerCase();
  return /^#[0-9a-f]{6}$/.test(text) ? text : '';
}

function isImageDataUrl(value) {
  return typeof value === 'string' && value.startsWith('data:image/');
}

/**
 * 概览页封面与莫奈取色持久化：
 * - 封面 dataURL 写入后回读校验，配额不足时返回 false 交由界面提示；
 * - 恢复默认封面会清空封面、裁切、种子色并关闭莫奈取色。
 */
export function useDashboardCover() {
  const storedCover = storageGetItem(DASHBOARD_STORAGE_KEYS.cover);
  const coverDataUrl = ref(isImageDataUrl(storedCover) ? storedCover : '');
  const coverCrop = ref(parseCoverCrop(storageGetItem(DASHBOARD_STORAGE_KEYS.coverCrop)));
  const coverSeed = ref(normalizeSeed(storageGetItem(DASHBOARD_STORAGE_KEYS.coverSeed)));
  const monetEnabled = ref(storageGetItem(DASHBOARD_STORAGE_KEYS.monet) === '1');

  function persistCoverState({ cover = '', crop = DEFAULT_COVER_CROP, seed = '', monet = false } = {}) {
    const nextCover = isImageDataUrl(cover) ? cover : '';
    const nextCrop = normalizeCoverCrop(crop);
    const nextSeed = normalizeSeed(seed);
    const nextMonet = !!monet;

    if (nextCover) {
      try {
        storageSetItem(DASHBOARD_STORAGE_KEYS.cover, nextCover);
      } catch {
        return false;
      }
      // storageSetItem 对配额错误静默忽略，这里回读校验是否真正写入成功
      if (storageGetItem(DASHBOARD_STORAGE_KEYS.cover) !== nextCover) return false;
    } else {
      storageRemoveItem(DASHBOARD_STORAGE_KEYS.cover);
    }

    storageSetItem(DASHBOARD_STORAGE_KEYS.coverCrop, serializeCoverCrop(nextCrop));
    if (nextSeed) storageSetItem(DASHBOARD_STORAGE_KEYS.coverSeed, nextSeed);
    else storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverSeed);
    if (nextMonet) storageSetItem(DASHBOARD_STORAGE_KEYS.monet, '1');
    else storageRemoveItem(DASHBOARD_STORAGE_KEYS.monet);

    coverDataUrl.value = nextCover;
    coverCrop.value = nextCrop;
    coverSeed.value = nextSeed;
    monetEnabled.value = nextMonet;
    return true;
  }

  function setMonetEnabled(enabled) {
    const next = !!enabled;
    if (next) storageSetItem(DASHBOARD_STORAGE_KEYS.monet, '1');
    else storageRemoveItem(DASHBOARD_STORAGE_KEYS.monet);
    monetEnabled.value = next;
  }

  function setCoverSeed(seed) {
    const normalized = normalizeSeed(seed);
    coverSeed.value = normalized;
    if (normalized) storageSetItem(DASHBOARD_STORAGE_KEYS.coverSeed, normalized);
    else storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverSeed);
  }

  function clearCover() {
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.cover);
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverCrop);
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverSeed);
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.monet);
    coverDataUrl.value = '';
    coverCrop.value = { ...DEFAULT_COVER_CROP };
    coverSeed.value = '';
    monetEnabled.value = false;
  }

  return {
    coverDataUrl,
    coverCrop,
    coverSeed,
    monetEnabled,
    persistCoverState,
    setMonetEnabled,
    setCoverSeed,
    clearCover
  };
}
