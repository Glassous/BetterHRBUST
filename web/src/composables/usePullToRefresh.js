import { onBeforeUnmount, onMounted, ref, unref } from 'vue';

/**
 * M3E 下拉刷新
 *
 * 只在滚动容器 scrollTop 为 0 且向下拖拽时接管手势：
 * 位移按 0.5 阻尼放大到 maxPull 上限，超过 threshold 即进入 armed，
 * 松手后进入 refreshing，await onRefresh() 完成再弹簧回落。
 *
 * 仅监听触摸事件，避免与桌面端文本选择/鼠标拖拽冲突。
 */
export function usePullToRefresh(target, onRefresh, options = {}) {
  const threshold = options.threshold ?? 80;
  const maxPull = options.maxPull ?? 140;
  const damping = options.damping ?? 0.5;
  const disabled = options.disabled;

  const distance = ref(0);
  const state = ref('idle'); // 'idle' | 'pulling' | 'armed' | 'refreshing' | 'settling'

  let startY = 0;
  let tracking = false;
  let settleTimer = 0;

  function node() {
    const value = unref(target);
    return value?.$el || value || null;
  }

  function reset(delay = 320) {
    clearTimeout(settleTimer);
    state.value = 'settling';
    distance.value = 0;
    settleTimer = window.setTimeout(() => {
      if (state.value === 'settling') state.value = 'idle';
    }, delay);
  }

  function onTouchStart(event) {
    if (disabled?.value) return;
    const el = node();
    if (!el || state.value === 'refreshing') return;
    if (event.touches.length !== 1) return;
    if (el.scrollTop > 0) return;
    startY = event.touches[0].clientY;
    tracking = true;
  }

  function onTouchMove(event) {
    if (!tracking || disabled?.value) return;
    const el = node();
    if (!el) return;
    if (el.scrollTop > 0) {
      tracking = false;
      distance.value = 0;
      state.value = 'idle';
      return;
    }

    const raw = event.touches[0].clientY - startY;
    if (raw <= 0) {
      if (distance.value !== 0) {
        distance.value = 0;
        state.value = 'idle';
      }
      return;
    }

    // 接管手势，阻止浏览器自身的滚动/回弹
    if (event.cancelable) event.preventDefault();
    const damped = Math.min(maxPull, raw * damping);
    distance.value = damped;
    state.value = damped >= threshold ? 'armed' : 'pulling';
  }

  async function onTouchEnd() {
    if (!tracking) return;
    tracking = false;
    if (state.value === 'refreshing') return;

    if (distance.value >= threshold) {
      state.value = 'refreshing';
      distance.value = threshold;
      try {
        await onRefresh?.();
      } finally {
        reset();
      }
      return;
    }

    reset(240);
  }

  onMounted(() => {
    const el = node();
    if (!el) return;
    el.addEventListener('touchstart', onTouchStart, { passive: true });
    el.addEventListener('touchmove', onTouchMove, { passive: false });
    el.addEventListener('touchend', onTouchEnd);
    el.addEventListener('touchcancel', onTouchEnd);
  });

  onBeforeUnmount(() => {
    const el = node();
    clearTimeout(settleTimer);
    if (!el) return;
    el.removeEventListener('touchstart', onTouchStart);
    el.removeEventListener('touchmove', onTouchMove);
    el.removeEventListener('touchend', onTouchEnd);
    el.removeEventListener('touchcancel', onTouchEnd);
  });

  return { distance, state, threshold };
}
