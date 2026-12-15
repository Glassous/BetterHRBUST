import { computed, ref } from 'vue';
import { storageGetItem, storageSetItem } from '@/services/storage.js';
import {
  DASHBOARD_CARD_IDS,
  DASHBOARD_STORAGE_KEYS,
  clampExtraHeight,
  parseCardOrder,
  parseHeaderExtra,
  parseHiddenItems,
  roughlyEqual,
  serializeCardOrder,
  serializeHeaderExtra,
  serializeHiddenItems
} from '@/utils/dashboardCustomization.js';

function sameOrder(a, b) {
  if (a.length !== b.length) return false;
  for (let i = 0; i < a.length; i += 1) {
    if (a[i] !== b[i]) return false;
  }
  return true;
}

function sameSet(a, b) {
  if (a.size !== b.size) return false;
  for (const value of a) {
    if (!b.has(value)) return false;
  }
  return true;
}

/**
 * 概览页布局持久化与编辑草稿状态：
 * - saved*：已持久化状态；
 * - draft*：自定义态草稿，保存前不影响已保存布局；
 * - 所有解析失败均安全回退默认。
 */
export function useDashboardLayout() {
  const savedOrder = ref(parseCardOrder(storageGetItem(DASHBOARD_STORAGE_KEYS.order)));
  const savedHidden = ref(parseHiddenItems(storageGetItem(DASHBOARD_STORAGE_KEYS.hidden)));
  const savedExtra = ref(parseHeaderExtra(storageGetItem(DASHBOARD_STORAGE_KEYS.extra)));

  const isCustomizing = ref(false);
  const draftOrder = ref([...savedOrder.value]);
  const draftHidden = ref(new Set(savedHidden.value));
  const draftExtra = ref(savedExtra.value);

  const activeOrder = computed(() => (isCustomizing.value ? draftOrder.value : savedOrder.value));
  const activeHidden = computed(() => (isCustomizing.value ? draftHidden.value : savedHidden.value));
  const activeExtra = computed(() => (isCustomizing.value ? draftExtra.value : savedExtra.value));

  const hasChanges = computed(() => {
    if (!sameOrder(draftOrder.value, savedOrder.value)) return true;
    if (!sameSet(draftHidden.value, savedHidden.value)) return true;
    return !roughlyEqual(draftExtra.value, savedExtra.value);
  });

  function enterCustomize() {
    draftOrder.value = [...savedOrder.value];
    draftHidden.value = new Set(savedHidden.value);
    draftExtra.value = savedExtra.value;
    isCustomizing.value = true;
  }

  function setDraftOrder(order) {
    draftOrder.value = Array.isArray(order) ? order : [...draftOrder.value];
  }

  function setDraftHidden(hidden) {
    draftHidden.value = hidden instanceof Set ? new Set(hidden) : new Set(hidden || []);
  }

  function hideDraftItem(id) {
    if (!id) return;
    const next = new Set(draftHidden.value);
    if (next.has(id)) return;
    next.add(id);
    draftHidden.value = next;
  }

  function showDraftItem(id) {
    if (!id) return;
    if (!draftHidden.value.has(id)) return;
    const next = new Set(draftHidden.value);
    next.delete(id);
    draftHidden.value = next;
  }

  function resetDraft() {
    draftOrder.value = [...DASHBOARD_CARD_IDS];
    draftHidden.value = new Set();
    draftExtra.value = 0;
  }

  function persistDraft(maxExtra) {
    const order = parseCardOrder(serializeCardOrder(draftOrder.value));
    const hidden = parseHiddenItems(serializeHiddenItems(draftHidden.value));
    const extra = clampExtraHeight(draftExtra.value, maxExtra);
    storageSetItem(DASHBOARD_STORAGE_KEYS.order, serializeCardOrder(order));
    storageSetItem(DASHBOARD_STORAGE_KEYS.hidden, serializeHiddenItems(hidden));
    storageSetItem(DASHBOARD_STORAGE_KEYS.extra, serializeHeaderExtra(extra, maxExtra));

    savedOrder.value = order;
    savedHidden.value = hidden;
    savedExtra.value = extra;
    draftOrder.value = [...order];
    draftHidden.value = new Set(hidden);
    draftExtra.value = extra;
    isCustomizing.value = false;
  }

  function discardCustomize() {
    draftOrder.value = [...savedOrder.value];
    draftHidden.value = new Set(savedHidden.value);
    draftExtra.value = savedExtra.value;
    isCustomizing.value = false;
  }

  return {
    savedOrder,
    savedHidden,
    savedExtra,
    isCustomizing,
    draftOrder,
    draftHidden,
    draftExtra,
    activeOrder,
    activeHidden,
    activeExtra,
    hasChanges,
    enterCustomize,
    setDraftOrder,
    setDraftHidden,
    hideDraftItem,
    showDraftItem,
    resetDraft,
    persistDraft,
    discardCustomize
  };
}
