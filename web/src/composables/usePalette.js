import { ref } from 'vue';
import { THEME_PALETTES } from '@/data/themePalettes.js';
import { storageGetItem, storageSetItem, storageRemoveItem } from '@/services/storage.js';

const PALETTE_KEY = 'better_hrbust_theme_palette';
const validPalettes = new Set(THEME_PALETTES.map(item=>item.id));
const normalizePalette = value => validPalettes.has(value) ? value : 'default';

function savedPalette() {
  try { return normalizePalette(storageGetItem(PALETTE_KEY)); }
  catch { return 'default'; }
}

const palette = ref(savedPalette());
const paletteSaveFailed = ref(false);

function applyPalette(value) {
  if (typeof document === 'undefined') return;
  const root = document.documentElement;
  if (value === 'default') root.removeAttribute('data-bth-palette');
  else root.dataset.bthPalette = value;
}

function setPalette(value) {
  const next = normalizePalette(value);
  palette.value = next;
  applyPalette(next);
  try {
    if (next === 'default') storageRemoveItem(PALETTE_KEY);
    else storageSetItem(PALETTE_KEY, next);
    // 即使旧版存储适配层静默忽略写入失败，也不要误报偏好已持久化。
    paletteSaveFailed.value = savedPalette() !== next;
  } catch {
    paletteSaveFailed.value = true;
  }
}
applyPalette(palette.value);

if (typeof window !== 'undefined') {
  window.addEventListener('storage', event => {
    if (event.key !== PALETTE_KEY) return;
    palette.value = normalizePalette(event.newValue);
    paletteSaveFailed.value = false;
    applyPalette(palette.value);
  });
}

export function usePalette() {
  return { palette, setPalette, paletteSaveFailed };
}
