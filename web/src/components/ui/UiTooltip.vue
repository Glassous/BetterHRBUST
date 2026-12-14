<template>
  <span
    ref="rootRef"
    class="inline-flex"
    @pointerenter="scheduleShow"
    @pointerleave="hide"
    @focusin="scheduleShow"
    @focusout="hide"
    @pointerdown="hide"
  >
    <slot />
    <span
      ref="panelRef"
      popover="manual"
      role="tooltip"
      class="ui-tooltip fixed m-0 border-0 px-2 py-1 rounded-[var(--md-sys-shape-corner-extra-small)] bg-[var(--md-sys-color-inverse-surface)] text-[var(--md-sys-color-inverse-on-surface)] shadow-[var(--md-sys-elevation-level1)] whitespace-nowrap pointer-events-none"
      :style="panelStyle"
    >
      {{ text }}
    </span>
  </span>
</template>

<script setup>
import { computed, onBeforeUnmount, ref } from 'vue';

/**
 * M3 Tooltip（Plain）
 *
 * 反色容器 + 4px 圆角 + label-small 字阶，悬停/聚焦 500ms 后出现，
 * 通过 [popover] 进入顶层，避免被侧栏滚动容器裁切。
 */
const props = defineProps({
  text: {
    type: String,
    default: ''
  },
  delay: {
    type: Number,
    default: 500
  },
  disabled: {
    type: Boolean,
    default: false
  },
  offset: {
    type: Number,
    default: 8
  }
});

const rootRef = ref(null);
const panelRef = ref(null);
const position = ref({ top: 0, left: 0 });
let timer = 0;

const panelStyle = computed(() => ({
  top: `${position.value.top}px`,
  left: `${position.value.left}px`
}));

function scheduleShow() {
  if (props.disabled || !props.text) return;
  clearTimeout(timer);
  timer = window.setTimeout(show, props.delay);
}

function show() {
  const root = rootRef.value;
  const panel = panelRef.value;
  if (!root || !panel) return;

  // 先进入顶层再测量：display:none 时 getBoundingClientRect 全为 0
  if (typeof panel.showPopover === 'function' && !panel.matches(':popover-open')) {
    try { panel.showPopover(); } catch { /* 已打开 */ }
  }

  const rect = root.getBoundingClientRect();
  const panelRect = panel.getBoundingClientRect();
  const width = panelRect.width || panel.offsetWidth || 0;
  const height = panelRect.height || panel.offsetHeight || 24;
  position.value = {
    top: rect.top - props.offset - height,
    left: rect.left + rect.width / 2 - width / 2
  };
}

function hide() {
  clearTimeout(timer);
  const panel = panelRef.value;
  if (panel && typeof panel.hidePopover === 'function' && panel.matches(':popover-open')) {
    try { panel.hidePopover(); } catch { /* 已关闭 */ }
  }
}

onBeforeUnmount(() => clearTimeout(timer));
</script>

<style scoped>
.ui-tooltip {
  font-size: var(--md-sys-typescale-label-small-size);
  line-height: var(--md-sys-typescale-label-small-line-height);
  font-weight: var(--md-sys-typescale-label-small-weight);
  letter-spacing: var(--md-sys-typescale-label-small-tracking);
}

.ui-tooltip:not(:popover-open) {
  display: none;
}

@supports not selector(:popover-open) {
  .ui-tooltip {
    display: none;
  }
}
</style>
