/**
 * Material 3 Expressive 形状库（MaterialShapes）
 *
 * 所有形状都表达成极坐标半径函数 r(θ)，采样后转成平滑闭合路径。
 * 这样做的好处是任意两个形状都能按同一组角度直接插值，
 * 加载指示器的形状变形（morph）不需要额外的路径对应算法。
 */

const TWO_PI = Math.PI * 2;

/** 圆 */
const circle = () => 0.5;

/** 椭圆 */
function ellipse(rx, ry) {
  return theta => (rx * ry) / Math.hypot(ry * Math.cos(theta), rx * Math.sin(theta));
}

/** 超椭圆：n=2 圆、n=4 圆角方、n 越大越接近矩形 */
function superellipse(rx, ry, n) {
  return theta => {
    const c = Math.abs(Math.cos(theta) / rx) ** n;
    const s = Math.abs(Math.sin(theta) / ry) ** n;
    return (c + s) ** (-1 / n);
  };
}

/** 正多边形（roundness 越大越圆润） */
function polygon(sides, rotation = 0, roundness = 0.28) {
  const apothem = 0.5 * Math.cos(Math.PI / sides);
  const step = TWO_PI / sides;
  return theta => {
    const local = (((theta - rotation) % step) + step) % step;
    const angleToEdge = local - step / 2;
    const radius = apothem / Math.cos(angleToEdge);
    return radius * (1 - roundness) + 0.5 * roundness;
  };
}

/** n 瓣花/曲奇：base 为基准半径，amp 为瓣幅 */
function lobed(lobes, base, amp, phase = 0) {
  return theta => base + amp * Math.cos(lobes * theta + phase);
}

/** 显式路径形状（非星形，无法用极坐标表达） */
const EXPLICIT = {
  arch: 'M 10,50 A 40,40 0 0 1 90,50 L 90,82 Q 90,94 78,94 L 22,94 Q 10,94 10,82 Z'
};

const RADIUS_FNS = {
  circle,
  oval: ellipse(0.5, 0.32),
  pill: superellipse(0.5, 0.26, 3.2),
  square: superellipse(0.5, 0.5, 5),
  diamond: polygon(4, -Math.PI / 2, 0.12),
  triangle: polygon(3, -Math.PI / 2, 0.22),
  pentagon: polygon(5, -Math.PI / 2, 0.26),
  hexagon: polygon(6, 0, 0.26),
  clover: lobed(4, 0.34, 0.16, Math.PI / 4),
  flower: lobed(8, 0.36, 0.13, Math.PI / 8),
  boom: lobed(15, 0.36, 0.15, 0),
  'cookie-4-sided': lobed(4, 0.42, 0.045, Math.PI / 4),
  'cookie-6-sided': lobed(6, 0.42, 0.04, 0),
  'cookie-7-sided': lobed(7, 0.42, 0.04, 0),
  'cookie-9-sided': lobed(9, 0.415, 0.045, -Math.PI / 2),
  'cookie-12-sided': lobed(12, 0.42, 0.035, 0),
  'soft-burst': lobed(10, 0.4, 0.085, 0),
  sunny: lobed(12, 0.4, 0.075, 0),
  'very-sunny': lobed(16, 0.4, 0.09, 0)
};

export const SHAPE_NAMES = Object.freeze([...Object.keys(RADIUS_FNS), ...Object.keys(EXPLICIT)]);

export function hasShape(name) {
  return Object.hasOwn(RADIUS_FNS, name) || Object.hasOwn(EXPLICIT, name);
}

const STEPS = 180;
const radiiCache = new Map();

/** 采样成半径数组（长度 STEPS，角度均匀分布） */
export function shapeRadii(name) {
  const key = hasShape(name) ? name : 'cookie-9-sided';
  if (radiiCache.has(key)) return radiiCache.get(key);
  const fn = RADIUS_FNS[key];
  const radii = new Array(STEPS);
  if (!fn) {
    // 显式路径形状无法极坐标化，退化成圆，仅用于占位
    radii.fill(0.5);
  } else {
    for (let i = 0; i < STEPS; i += 1) {
      const theta = (i / STEPS) * TWO_PI;
      radii[i] = Math.max(0.02, fn(theta));
    }
  }
  radiiCache.set(key, radii);
  return radii;
}

/** 半径数组 → 平滑闭合路径 */
export function radiiToPath(radii, size = 100) {
  const half = size / 2;
  const points = radii.map((r, i) => {
    const theta = (i / radii.length) * TWO_PI;
    return [half + r * size * Math.cos(theta), half + r * size * Math.sin(theta)];
  });

  const mid = (a, b) => [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];
  const firstMid = mid(points[points.length - 1], points[0]);
  let d = `M ${firstMid[0].toFixed(2)} ${firstMid[1].toFixed(2)}`;

  for (let i = 0; i < points.length; i += 1) {
    const current = points[i];
    const next = points[(i + 1) % points.length];
    const m = mid(current, next);
    d += ` Q ${current[0].toFixed(2)} ${current[1].toFixed(2)} ${m[0].toFixed(2)} ${m[1].toFixed(2)}`;
  }
  return `${d} Z`;
}

/** 形状名 → 路径 */
export function shapePath(name, size = 100) {
  if (Object.hasOwn(EXPLICIT, name)) return EXPLICIT[name];
  return radiiToPath(shapeRadii(name), size);
}

/** 两个形状按 t ∈ [0,1] 插值出的路径 */
export function morphPath(fromName, toName, t, size = 100) {
  const a = shapeRadii(fromName);
  const b = shapeRadii(toName);
  const clamped = Math.min(1, Math.max(0, t));
  const mixed = a.map((value, i) => value + (b[i] - value) * clamped);
  return radiiToPath(mixed, size);
}

/** 形状序列中第 index 段、进度 t 的路径 */
export function sequencePath(names, index, t, size = 100) {
  if (!names.length) return shapePath('circle', size);
  const from = names[index % names.length];
  const to = names[(index + 1) % names.length];
  return morphPath(from, to, t, size);
}
