/**
 * 封面主色提取与莫奈取色派生（纯 JS，无 DOM / 路径别名依赖）
 *
 * - extractSeedColorFromPixels：对 RGBA 像素做量化分桶，偏好饱和/中等明度的主色；
 * - deriveMonetPalette：以种子色推导深浅两套可读色板（primary / container / secondary / tertiary 等）；
 * - paletteToCssVars：映射为 --md-sys-color-* 内联变量。
 */

export function clamp(value, min, max) {
  const num = Number(value);
  if (!Number.isFinite(num)) return min;
  return Math.min(max, Math.max(min, num));
}

export function normalizeHex(hex) {
  if (typeof hex !== 'string') return null;
  let text = hex.trim().toLowerCase();
  if (!text) return null;
  if (!text.startsWith('#')) text = `#${text}`;
  if (/^#[0-9a-f]{3}$/.test(text)) {
    text = `#${text[1]}${text[1]}${text[2]}${text[2]}${text[3]}${text[3]}`;
  }
  return /^#[0-9a-f]{6}$/.test(text) ? text : null;
}

export function hexToRgb(hex) {
  const normalized = normalizeHex(hex) || '#6366f1';
  return {
    r: parseInt(normalized.slice(1, 3), 16),
    g: parseInt(normalized.slice(3, 5), 16),
    b: parseInt(normalized.slice(5, 7), 16)
  };
}

export function rgbToHex(r, g, b) {
  const toByte = value => Math.round(clamp(value, 0, 255)).toString(16).padStart(2, '0');
  return `#${toByte(r)}${toByte(g)}${toByte(b)}`;
}

/** RGB(0..255) -> HSL，h: 0..360，s/l: 0..1 */
export function rgbToHsl(r, g, b) {
  const rn = clamp(r, 0, 255) / 255;
  const gn = clamp(g, 0, 255) / 255;
  const bn = clamp(b, 0, 255) / 255;
  const max = Math.max(rn, gn, bn);
  const min = Math.min(rn, gn, bn);
  const l = (max + min) / 2;
  if (max === min) return { h: 0, s: 0, l };
  const d = max - min;
  const s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
  let h;
  if (max === rn) h = ((gn - bn) / d + (gn < bn ? 6 : 0)) * 60;
  else if (max === gn) h = ((bn - rn) / d + 2) * 60;
  else h = ((rn - gn) / d + 4) * 60;
  return { h, s, l };
}

/** HSL -> { r, g, b } (0..255) */
export function hslToRgb(h, s, l) {
  const hue = ((Number(h) % 360) + 360) % 360;
  const sat = clamp(s, 0, 1);
  const light = clamp(l, 0, 1);
  const c = (1 - Math.abs(2 * light - 1)) * sat;
  const x = c * (1 - Math.abs(((hue / 60) % 2) - 1));
  const m = light - c / 2;
  let rp = 0;
  let gp = 0;
  let bp = 0;
  if (hue < 60) [rp, gp, bp] = [c, x, 0];
  else if (hue < 120) [rp, gp, bp] = [x, c, 0];
  else if (hue < 180) [rp, gp, bp] = [0, c, x];
  else if (hue < 240) [rp, gp, bp] = [0, x, c];
  else if (hue < 300) [rp, gp, bp] = [x, 0, c];
  else [rp, gp, bp] = [c, 0, x];
  return {
    r: Math.round((rp + m) * 255),
    g: Math.round((gp + m) * 255),
    b: Math.round((bp + m) * 255)
  };
}

export function hslToHex(h, s, l) {
  const { r, g, b } = hslToRgb(h, s, l);
  return rgbToHex(r, g, b);
}

function channelToLinear(value) {
  const c = clamp(value, 0, 255) / 255;
  return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
}

export function relativeLuminance(hex) {
  const { r, g, b } = hexToRgb(hex);
  return 0.2126 * channelToLinear(r) + 0.7152 * channelToLinear(g) + 0.0722 * channelToLinear(b);
}

export function contrastRatio(hexA, hexB) {
  const la = relativeLuminance(hexA);
  const lb = relativeLuminance(hexB);
  const lighter = Math.max(la, lb);
  const darker = Math.min(la, lb);
  return (lighter + 0.05) / (darker + 0.05);
}

/** 在白字 / 深字之间选择对比度更高的一个 */
export function pickReadableOn(backgroundHex) {
  const white = contrastRatio(backgroundHex, '#ffffff');
  const dark = contrastRatio(backgroundHex, '#111318');
  return white >= dark ? '#ffffff' : '#111318';
}

/**
 * 从 RGBA 像素数组提取主色。
 * 先按 4bit/通道量化分桶，并给饱和/中等明度颜色更高权重，避免灰白背景抢占主色。
 */
export function extractSeedColorFromPixels(pixels, fallback = '#6366f1') {
  const safeFallback = normalizeHex(fallback) || '#6366f1';
  const data = pixels || [];
  const length = data.length || 0;
  if (length < 4) return safeFallback;

  const vividBuckets = new Map();
  const allBuckets = new Map();
  let sampled = 0;

  for (let i = 0; i + 3 < length; i += 4) {
    const r = Number(data[i]);
    const g = Number(data[i + 1]);
    const b = Number(data[i + 2]);
    const a = Number(data[i + 3]);
    if (![r, g, b, a].every(Number.isFinite)) continue;
    if (a < 128) continue;

    const key = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
    let all = allBuckets.get(key);
    if (!all) {
      all = { r: 0, g: 0, b: 0, count: 0 };
      allBuckets.set(key, all);
    }
    all.r += r;
    all.g += g;
    all.b += b;
    all.count += 1;

    const { s, l } = rgbToHsl(r, g, b);
    if (l > 0.06 && l < 0.94 && s > 0.12) {
      const weight = 0.35 + s * 1.8 + (1 - Math.abs(l - 0.55)) * 0.5;
      let bucket = vividBuckets.get(key);
      if (!bucket) {
        bucket = { r: 0, g: 0, b: 0, weight: 0 };
        vividBuckets.set(key, bucket);
      }
      bucket.r += r * weight;
      bucket.g += g * weight;
      bucket.b += b * weight;
      bucket.weight += weight;
    }
    sampled += 1;
  }

  if (!sampled) return safeFallback;

  let bestVivid = null;
  for (const bucket of vividBuckets.values()) {
    if (!bestVivid || bucket.weight > bestVivid.weight) bestVivid = bucket;
  }
  if (bestVivid && bestVivid.weight > 0) {
    return rgbToHex(bestVivid.r / bestVivid.weight, bestVivid.g / bestVivid.weight, bestVivid.b / bestVivid.weight);
  }

  let bestAll = null;
  for (const bucket of allBuckets.values()) {
    if (!bestAll || bucket.count > bestAll.count) bestAll = bucket;
  }
  if (bestAll && bestAll.count > 0) {
    return rgbToHex(bestAll.r / bestAll.count, bestAll.g / bestAll.count, bestAll.b / bestAll.count);
  }
  return safeFallback;
}

/**
 * 由封面种子色派生莫奈取色色板。
 * 浅色模式：主色较深、容器较浅、容器文字较深；
 * 深色模式：主色较亮、容器较深、容器文字较亮；
 * 主色上的 on 色自动选择黑/白中对比度更高者，保证深浅主题均可读。
 */
export function deriveMonetPalette(seedHex, isDark = false) {
  const seed = normalizeHex(seedHex) || '#6366f1';
  const { r, g, b } = hexToRgb(seed);
  const hsl = rgbToHsl(r, g, b);
  const h = hsl.h;
  const s = clamp(hsl.s, 0.18, 0.9);
  const tertiaryHue = (h + 60) % 360;

  const make = (hue, sat, light) => hslToHex(hue, clamp(sat, 0, 1), clamp(light, 0, 1));

  if (!isDark) {
    const primary = make(h, clamp(s, 0.48, 0.78), 0.4);
    const primaryContainer = make(h, clamp(s * 0.55, 0.32, 0.6), 0.9);
    const secondary = make(h, clamp(s * 0.55, 0.18, 0.45), 0.42);
    const secondaryContainer = make(h, clamp(s * 0.4, 0.2, 0.45), 0.91);
    const tertiary = make(tertiaryHue, clamp(s * 0.85, 0.35, 0.7), 0.42);
    const tertiaryContainer = make(tertiaryHue, clamp(s * 0.5, 0.3, 0.55), 0.9);
    return {
      primary,
      onPrimary: pickReadableOn(primary),
      primaryContainer,
      onPrimaryContainer: make(h, clamp(s * 0.6, 0.35, 0.65), 0.16),
      secondary,
      onSecondary: pickReadableOn(secondary),
      secondaryContainer,
      onSecondaryContainer: make(h, clamp(s * 0.45, 0.25, 0.5), 0.17),
      tertiary,
      onTertiary: pickReadableOn(tertiary),
      tertiaryContainer,
      onTertiaryContainer: make(tertiaryHue, clamp(s * 0.55, 0.3, 0.6), 0.17),
      surfaceTint: primary,
      inversePrimary: make(h, clamp(s, 0.45, 0.75), 0.74)
    };
  }

  const primary = make(h, clamp(s, 0.45, 0.72), 0.78);
  const primaryContainer = make(h, clamp(s * 0.55, 0.32, 0.6), 0.3);
  const secondary = make(h, clamp(s * 0.45, 0.18, 0.4), 0.78);
  const secondaryContainer = make(h, clamp(s * 0.4, 0.2, 0.42), 0.25);
  const tertiary = make(tertiaryHue, clamp(s * 0.8, 0.35, 0.65), 0.78);
  const tertiaryContainer = make(tertiaryHue, clamp(s * 0.5, 0.3, 0.55), 0.28);
  return {
    primary,
    onPrimary: pickReadableOn(primary),
    primaryContainer,
    onPrimaryContainer: make(h, clamp(s * 0.5, 0.3, 0.55), 0.92),
    secondary,
    onSecondary: pickReadableOn(secondary),
    secondaryContainer,
    onSecondaryContainer: make(h, clamp(s * 0.4, 0.22, 0.45), 0.92),
    tertiary,
    onTertiary: pickReadableOn(tertiary),
    tertiaryContainer,
    onTertiaryContainer: make(tertiaryHue, clamp(s * 0.5, 0.28, 0.5), 0.92),
    surfaceTint: primary,
    inversePrimary: make(h, clamp(s, 0.45, 0.75), 0.4)
  };
}

export function paletteToCssVars(palette) {
  const vars = {};
  if (!palette || typeof palette !== 'object') return vars;
  for (const [key, value] of Object.entries(palette)) {
    if (typeof value !== 'string') continue;
    const kebab = key.replace(/[A-Z]/g, match => `-${match.toLowerCase()}`);
    vars[`--md-sys-color-${kebab}`] = value;
  }
  return vars;
}
