/**
 * Material 3 Expressive 动效工具
 *
 * 与 Compose `spring(dampingRatio, stiffness)` 同源：单位质量阻尼谐振子
 *   x'' + 2ζω₀x' + ω₀²x = ω₀²  (ω₀ = √stiffness)
 *
 * 提供三件事：
 *   1. SPRINGS       —— 六个 ExpressiveMotionTokens 弹簧规格
 *   2. springFrames  —— 采样成 Web Animations 关键帧
 *   3. springEasing  —— 采样成 CSS `linear()` 缓动字符串
 */

export const SPRINGS = {
  'spatial-default': { damping: 0.8, stiffness: 380 },
  'spatial-fast': { damping: 0.6, stiffness: 800 },
  'spatial-slow': { damping: 0.8, stiffness: 200 },
  'effects-default': { damping: 1, stiffness: 1600 },
  'effects-fast': { damping: 1, stiffness: 3800 },
  'effects-slow': { damping: 1, stiffness: 800 }
};

const DEFAULT_THRESHOLD = 0.001;
const easingCache = new Map();

export function prefersReducedMotion() {
  return typeof window !== 'undefined'
    && typeof window.matchMedia === 'function'
    && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

/** 弹簧在 t 秒时的位移（0 → 1，允许过冲 > 1） */
export function springValue(t, damping, stiffness) {
  const w0 = Math.sqrt(stiffness);
  if (Math.abs(damping - 1) < 1e-6) {
    const decay = Math.exp(-w0 * t);
    return 1 - decay * (1 + w0 * t);
  }
  if (damping < 1) {
    const wd = w0 * Math.sqrt(1 - damping * damping);
    const decay = Math.exp(-damping * w0 * t);
    return 1 - decay * (Math.cos(wd * t) + ((damping * w0) / wd) * Math.sin(wd * t));
  }
  const s = Math.sqrt(damping * damping - 1);
  const r1 = -w0 * (damping - s);
  const r2 = -w0 * (damping + s);
  const c2 = -r1 / (r2 - r1);
  const c1 = 1 - c2;
  return 1 - (c1 * Math.exp(r1 * t) + c2 * Math.exp(r2 * t));
}

/** 位移收敛到阈值所需时长（毫秒） */
export function springDuration(damping, stiffness, threshold = DEFAULT_THRESHOLD) {
  const w0 = Math.sqrt(stiffness);
  if (Math.abs(damping - 1) < 1e-6) {
    let lo = 0;
    let hi = 20;
    for (let i = 0; i < 60; i += 1) {
      const mid = (lo + hi) / 2;
      if (Math.exp(-mid) * (1 + mid) > threshold) lo = mid;
      else hi = mid;
    }
    return (((lo + hi) / 2) / w0) * 1000;
  }
  if (damping < 1) {
    return (-Math.log(threshold) / (damping * w0)) * 1000;
  }
  const s = Math.sqrt(damping * damping - 1);
  const slow = Math.abs(-w0 * (damping - s));
  return (-Math.log(threshold) / slow) * 1000;
}

/**
 * 采样成 WAAPI 关键帧。
 * @returns {{ duration: number, frames: Array<{ offset: number, value: number }> }}
 */
export function springFrames({
  damping = 0.8,
  stiffness = 380,
  from = 0,
  to = 1,
  samples = 34,
  threshold = DEFAULT_THRESHOLD
} = {}) {
  const duration = springDuration(damping, stiffness, threshold);
  const frames = [];
  for (let i = 0; i <= samples; i += 1) {
    const ratio = i / samples;
    const value = i === 0 ? from : i === samples ? to : from + (to - from) * springValue((ratio * duration) / 1000, damping, stiffness);
    frames.push({ offset: Number(ratio.toFixed(4)), value });
  }
  return { duration, frames };
}

/** 采样成 CSS `linear()` 缓动字符串（带缓存） */
export function springEasing(damping = 0.8, stiffness = 380) {
  const key = `${damping}/${stiffness}`;
  if (easingCache.has(key)) return easingCache.get(key);
  const { frames } = springFrames({ damping, stiffness, samples: 26 });
  const stops = frames.map(frame => `${Number(frame.value.toFixed(5))} ${Number((frame.offset * 100).toFixed(2))}%`);
  const css = `linear(${stops.join(', ')})`;
  easingCache.set(key, css);
  return css;
}

/** 按令牌名取弹簧规格 */
export function springByName(name) {
  return SPRINGS[name] || SPRINGS['spatial-default'];
}

/**
 * 用弹簧驱动一次 WAAPI 动画。
 * @param {Element} element
 * @param {(value: number) => object} buildFrame 把 0→1 的弹簧值映射成关键帧属性
 */
export function animateSpring(element, buildFrame, options = {}) {
  if (!element || typeof element.animate !== 'function') return null;
  const {
    name = 'spatial-default',
    from = 0,
    to = 1,
    duration: forcedDuration,
    fill = 'none',
    delay = 0,
    onFinish
  } = options;
  const spec = springByName(name);

  if (prefersReducedMotion()) {
    const animation = element.animate([buildFrame(from), buildFrame(to)], {
      duration: 1,
      delay,
      fill,
      easing: 'linear'
    });
    animation.addEventListener('finish', () => onFinish?.());
    return animation;
  }

  const { duration, frames } = springFrames({ ...spec, from, to });
  const animation = element.animate(
    frames.map(frame => ({ ...buildFrame(frame.value), offset: frame.offset })),
    { duration: forcedDuration || duration, delay, fill, easing: 'linear' }
  );
  animation.addEventListener('finish', () => onFinish?.());
  return animation;
}
