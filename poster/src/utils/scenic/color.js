/**
 * 风景渲染基础颜色与数学工具
 *
 * 对齐桌面端 `desktop/internal/theme/scenic_spec.go` 中的 ui.Color / Fade / LerpColor 行为：
 * 颜色统一使用 { r, g, b, a }（0–255），alpha 通过 withAlpha 设置为绝对透明度。
 */

const HEX_RE = /^#?([0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i;

/** 解析 #RGB / #RRGGBB / #RRGGBBAA 为 { r, g, b, a }。 */
export function hexToColor(hex) {
  const text = String(hex || '').trim();
  const match = text.match(HEX_RE);
  if (!match) return { r: 0, g: 0, b: 0, a: 255 };
  let value = match[1];
  if (value.length === 3) {
    value = value.split('').map(ch => ch + ch).join('');
  }
  const r = Number.parseInt(value.slice(0, 2), 16);
  const g = Number.parseInt(value.slice(2, 4), 16);
  const b = Number.parseInt(value.slice(4, 6), 16);
  const a = value.length === 8 ? Number.parseInt(value.slice(6, 8), 16) : 255;
  return { r, g, b, a };
}

/** 按比例调整透明度（对齐 Go 的 ui.Color.Alpha：在现有 alpha 上相乘）。 */
export function withAlpha(color, alpha) {
  const a = clamp(Number(alpha), 0, 1);
  return { r: color.r, g: color.g, b: color.b, a: Math.round((color.a / 255) * a * 255) };
}

/** 设置绝对透明度（0–1）。 */
export function setAlpha(color, alpha) {
  const a = clamp(Number(alpha), 0, 1);
  return { r: color.r, g: color.g, b: color.b, a: Math.round(a * 255) };
}

/** 输出 CSS rgba() 字符串。 */
export function cssColor(color, alpha) {
  const c = alpha === undefined ? color : withAlpha(color, alpha);
  const a = c.a / 255;
  return `rgba(${c.r}, ${c.g}, ${c.b}, ${Number(a.toFixed(4))})`;
}

/** 在 sRGB 空间逐通道线性插值，四舍五入对齐 Go 的 math.Round。 */
export function lerpColor(a, b, t) {
  const k = clamp(Number(t), 0, 1);
  const mix = (x, y) => {
    const value = Math.round(x + (y - x) * k);
    return Math.min(255, Math.max(0, value));
  };
  return {
    r: mix(a.r, b.r),
    g: mix(a.g, b.g),
    b: mix(a.b, b.b),
    a: mix(a.a, b.a)
  };
}

/** 平滑淡出：v <= start 返回 1；v >= end 返回 0。 */
export function fade(v, start, end) {
  if (end === start) return v < start ? 1 : 0;
  const t = clamp((v - start) / (end - start), 0, 1);
  return 1 - t * t * (3 - 2 * t);
}

export function clamp(value, min, max) {
  if (Number.isNaN(value)) return min;
  if (value < min) return min;
  if (value > max) return max;
  return value;
}

export function clamp01(value) {
  return clamp(value, 0, 1);
}

/** 常用纯白/透明色，避免重复解析。 */
export const WHITE = hexToColor('#FFFFFF');
