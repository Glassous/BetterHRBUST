/**
 * 生成 Material 3 Expressive 弹簧缓动的 CSS `linear()` 采样。
 *
 * 与 Compose `spring(dampingRatio, stiffness)` 同源：单位质量阻尼谐振子
 *   x'' + 2ζω₀x' + ω₀²x = ω₀²  (ω₀ = √stiffness)
 * 采样到 CSS `linear()` 停靠点，保留弹簧的过冲与回弹。
 *
 * 用法：node scripts/gen-spring-easing.mjs
 * 产物：src/styles/m3e/generated-springs.css
 */
import { writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = resolve(HERE, '../src/styles/m3e/generated-springs.css');

/** AndroidX ExpressiveMotionTokens */
const SPRINGS = {
  'spatial-default': { damping: 0.8, stiffness: 380 },
  'spatial-fast': { damping: 0.6, stiffness: 800 },
  'spatial-slow': { damping: 0.8, stiffness: 200 },
  'effects-default': { damping: 1.0, stiffness: 1600 },
  'effects-fast': { damping: 1.0, stiffness: 3800 },
  'effects-slow': { damping: 1.0, stiffness: 800 }
};

const THRESHOLD = 0.001;
const SAMPLES = 34;

function displacement(t, damping, stiffness) {
  const w0 = Math.sqrt(stiffness);
  if (Math.abs(damping - 1) < 1e-6) {
    const e = Math.exp(-w0 * t);
    return 1 - e * (1 + w0 * t);
  }
  if (damping < 1) {
    const wd = w0 * Math.sqrt(1 - damping * damping);
    const e = Math.exp(-damping * w0 * t);
    return 1 - e * (Math.cos(wd * t) + ((damping * w0) / wd) * Math.sin(wd * t));
  }
  const s = Math.sqrt(damping * damping - 1);
  const r1 = -w0 * (damping - s);
  const r2 = -w0 * (damping + s);
  const c2 = -r1 / (r2 - r1);
  const c1 = 1 - c2;
  return 1 - (c1 * Math.exp(r1 * t) + c2 * Math.exp(r2 * t));
}

/** 达到阈值所需时长（秒） */
function settleTime(damping, stiffness) {
  if (Math.abs(damping - 1) < 1e-6) {
    const w0 = Math.sqrt(stiffness);
    // e^(-x)(1+x) = threshold，用二分求解
    let lo = 0;
    let hi = 20;
    for (let i = 0; i < 80; i += 1) {
      const mid = (lo + hi) / 2;
      const value = Math.exp(-mid) * (1 + mid);
      if (value > THRESHOLD) lo = mid;
      else hi = mid;
    }
    return ((lo + hi) / 2) / w0;
  }
  if (damping < 1) {
    return -Math.log(THRESHOLD) / (damping * Math.sqrt(stiffness));
  }
  // 过阻尼：以慢根估算
  const w0 = Math.sqrt(stiffness);
  const s = Math.sqrt(damping * damping - 1);
  const slow = Math.abs(-w0 * (damping - s));
  return -Math.log(THRESHOLD) / slow;
}

function toLinear({ damping, stiffness }) {
  const duration = settleTime(damping, stiffness);
  const stops = [];
  for (let i = 0; i <= SAMPLES; i += 1) {
    const t = (i / SAMPLES) * duration;
    let value = displacement(t, damping, stiffness);
    if (i === 0) value = 0;
    if (i === SAMPLES) value = 1;
    stops.push(`${Number(value.toFixed(5))} ${Number(((i / SAMPLES) * 100).toFixed(2))}%`);
  }
  return { duration, css: `linear(${stops.join(', ')})` };
}

const header = [
  '/*',
  ' * 由 scripts/gen-spring-easing.mjs 生成，请勿手工编辑。',
  ' * 数值对应 AndroidX ExpressiveMotionTokens 的六个弹簧规格。'
];
const body = [];
const meta = [];

for (const [name, spec] of Object.entries(SPRINGS)) {
  const { duration, css } = toLinear(spec);
  body.push(`  --md-sys-motion-spring-${name}: ${css};`);
  meta.push(` *   ${name}: spring(${spec.damping}, ${spec.stiffness}) ≈ ${Math.round(duration * 1000)}ms`);
}

header.push(' *', ...meta, ' */', '', ':root {');

writeFileSync(OUT, `${[...header, ...body, '}', ''].join('\n')}\n`, 'utf8');
console.log(`wrote ${OUT}`);
for (const line of meta) console.log(line.replace(' *   ', ''));
