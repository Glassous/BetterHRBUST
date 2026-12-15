import { computed, ref } from 'vue';
import { storageGetItem, storageRemoveItem, storageSetItem } from '@/services/storage.js';
import { deleteCoverMedia, getCoverMedia, putCoverMedia } from '@/services/coverMediaStore.js';
import { DASHBOARD_STORAGE_KEYS } from '@/utils/dashboardCustomization.js';
import {
  COVER_KINDS,
  DEFAULT_COVER_CROP,
  normalizeCoverCrop,
  normalizeCoverKind,
  normalizeCoverPlayback,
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
 * - 静态图 / 动态封面首帧 dataURL 存 localStorage；动图与视频 Blob 存 IndexedDB；
 * - 恢复默认封面会清空封面、裁切、种子色、媒体 Blob 并关闭莫奈取色。
 */
export function useDashboardCover() {
  const storedCover = storageGetItem(DASHBOARD_STORAGE_KEYS.cover);
  const coverDataUrl = ref(isImageDataUrl(storedCover) ? storedCover : '');
  const coverCrop = ref(parseCoverCrop(storageGetItem(DASHBOARD_STORAGE_KEYS.coverCrop)));
  const coverSeed = ref(normalizeSeed(storageGetItem(DASHBOARD_STORAGE_KEYS.coverSeed)));
  const coverTransparent = ref(storageGetItem(DASHBOARD_STORAGE_KEYS.coverTransparent) === '1');
  const coverKind = ref(normalizeCoverKind(storageGetItem(DASHBOARD_STORAGE_KEYS.coverKind)));
  const coverPlayback = ref(normalizeCoverPlayback(storageGetItem(DASHBOARD_STORAGE_KEYS.coverPlayback)));
  const coverMediaBlob = ref(null);
  const coverMediaUrl = ref('');
  const monetEnabled = ref(storageGetItem(DASHBOARD_STORAGE_KEYS.monet) === '1');

  function setMediaUrl(blob) {
    if (coverMediaUrl.value) {
      try { URL.revokeObjectURL(coverMediaUrl.value); } catch { /* ignore */ }
    }
    coverMediaUrl.value = blob && typeof URL !== 'undefined' && URL.createObjectURL ? URL.createObjectURL(blob) : '';
  }

  function applyMediaBlob(blob) {
    coverMediaBlob.value = blob || null;
    setMediaUrl(coverMediaBlob.value);
  }

  async function loadStoredMedia() {
    if (coverKind.value === COVER_KINDS.STATIC) return;
    const record = await getCoverMedia();
    if (record?.blob) {
      if (coverKind.value === COVER_KINDS.STATIC) return;
      applyMediaBlob(record.blob);
    }
  }
  loadStoredMedia();

  const effectiveKind = computed(() => {
    if (coverKind.value === COVER_KINDS.STATIC) return COVER_KINDS.STATIC;
    return coverMediaUrl.value ? coverKind.value : COVER_KINDS.STATIC;
  });

  /**
   * 保存封面状态。mediaBlob 仅在选择新媒体时需要传；保留原有动态媒体时可传 null 且 keepMedia=true。
   */
  async function persistCoverState({
    cover = '',
    crop = DEFAULT_COVER_CROP,
    seed = '',
    monet = false,
    kind = COVER_KINDS.STATIC,
    playback = 'loop',
    mediaBlob = null,
    keepMedia = false,
    transparent = false
  } = {}) {
    const nextCover = isImageDataUrl(cover) ? cover : '';
    const nextCrop = normalizeCoverCrop(crop);
    const nextSeed = normalizeSeed(seed);
    const nextMonet = !!monet;
    const nextKind = normalizeCoverKind(kind);
    const nextPlayback = normalizeCoverPlayback(playback);

    if (nextCover) {
      try {
        storageSetItem(DASHBOARD_STORAGE_KEYS.cover, nextCover);
      } catch {
        return false;
      }
      if (storageGetItem(DASHBOARD_STORAGE_KEYS.cover) !== nextCover) return false;
    } else {
      storageRemoveItem(DASHBOARD_STORAGE_KEYS.cover);
    }

    storageSetItem(DASHBOARD_STORAGE_KEYS.coverCrop, serializeCoverCrop(nextCrop));
    if (nextSeed) storageSetItem(DASHBOARD_STORAGE_KEYS.coverSeed, nextSeed);
    else storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverSeed);
    if (nextMonet) storageSetItem(DASHBOARD_STORAGE_KEYS.monet, '1');
    else storageRemoveItem(DASHBOARD_STORAGE_KEYS.monet);
    if (transparent) storageSetItem(DASHBOARD_STORAGE_KEYS.coverTransparent, '1');
    else storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverTransparent);
    if (nextKind === COVER_KINDS.STATIC) storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverKind);
    else storageSetItem(DASHBOARD_STORAGE_KEYS.coverKind, nextKind);
    storageSetItem(DASHBOARD_STORAGE_KEYS.coverPlayback, nextPlayback);

    if (nextKind === COVER_KINDS.STATIC) {
      await deleteCoverMedia();
      applyMediaBlob(null);
    } else if (mediaBlob) {
      const ok = await putCoverMedia(mediaBlob, { kind: nextKind, type: mediaBlob.type || '' });
      if (!ok) return false;
      applyMediaBlob(mediaBlob);
    } else if (keepMedia && coverMediaBlob.value) {
      // 复用现有动态媒体，保持当前缓存与 URL。
    } else {
      // 动态类型但缺少媒体数据：回退为静态首帧，避免展示破图。
      await deleteCoverMedia();
      applyMediaBlob(null);
    }

    coverDataUrl.value = nextCover;
    coverCrop.value = nextCrop;
    coverSeed.value = nextSeed;
    coverKind.value = nextKind;
    coverPlayback.value = nextPlayback;
    coverTransparent.value = !!transparent;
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
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverTransparent);
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverKind);
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.coverPlayback);
    storageRemoveItem(DASHBOARD_STORAGE_KEYS.monet);
    deleteCoverMedia();
    coverDataUrl.value = '';
    coverCrop.value = { ...DEFAULT_COVER_CROP };
    coverSeed.value = '';
    coverKind.value = COVER_KINDS.STATIC;
    coverPlayback.value = 'loop';
    coverTransparent.value = false;
    applyMediaBlob(null);
    monetEnabled.value = false;
  }

  return {
    coverDataUrl,
    coverCrop,
    coverSeed,
    coverKind,
    coverPlayback,
    coverTransparent,
    coverMediaBlob,
    coverMediaUrl,
    effectiveKind,
    monetEnabled,
    persistCoverState,
    setMonetEnabled,
    setCoverSeed,
    clearCover
  };
}
