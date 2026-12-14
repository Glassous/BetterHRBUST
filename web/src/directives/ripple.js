/**
 * M3E 涟漪指令：v-ripple
 *
 * 指针按下时从落点生成一个圆形涟漪，按 Expressive 快速空间弹簧扩散，
 * 再用效果弹簧淡出。涟漪层用 `z-index: -1` + 宿主 `isolation: isolate`
 * 落在背景之上、正文之下，因此不需要给组件额外包内容容器。
 *
 * 用法：
 *   <button v-ripple class="md-state-layer">…</button>
 *   <button v-ripple="{ disabled: loading }">…</button>
 */
import { prefersReducedMotion } from '@/utils/motion.js';

const HOST_CLASS = 'md-ripple-host';
const WAVE_CLASS = 'md-ripple-wave';

const RIPPLE_OPACITY = 0.12;

function spawnWave(el, event) {
  if (el.disabled || el.getAttribute('aria-disabled') === 'true') return;

  const rect = el.getBoundingClientRect();
  if (!rect.width || !rect.height) return;

  const x = event.clientX - rect.left;
  const y = event.clientY - rect.top;
  // 半径要覆盖到最远的角
  const radius = Math.hypot(Math.max(x, rect.width - x), Math.max(y, rect.height - y));

  const wave = document.createElement('span');
  wave.className = WAVE_CLASS;
  wave.style.width = `${radius * 2}px`;
  wave.style.height = `${radius * 2}px`;
  wave.style.left = `${x - radius}px`;
  wave.style.top = `${y - radius}px`;

  el.appendChild(wave);

  const remove = () => wave.remove();

  if (prefersReducedMotion() || typeof wave.animate !== 'function') {
    remove();
    return;
  }

  wave.animate(
    [
      { transform: 'scale(0)', opacity: RIPPLE_OPACITY },
      { transform: 'scale(1)', opacity: RIPPLE_OPACITY, offset: 0.45 },
      { transform: 'scale(1)', opacity: 0 }
    ],
    {
      duration: 520,
      easing: 'cubic-bezier(0.2, 0, 0, 1)',
      fill: 'forwards'
    }
  ).addEventListener('finish', remove);
}

function onPointerDown(event) {
  if (event.pointerType === 'mouse' && event.button !== 0) return;
  spawnWave(event.currentTarget, event);
}

export default {
  mounted(el, binding) {
    if (binding.value === false) return;
    el.classList.add(HOST_CLASS);
    el.addEventListener('pointerdown', onPointerDown);
    el.__m3eRipple = onPointerDown;
  },
  unmounted(el) {
    if (el.__m3eRipple) {
      el.removeEventListener('pointerdown', el.__m3eRipple);
      delete el.__m3eRipple;
    }
  }
};
