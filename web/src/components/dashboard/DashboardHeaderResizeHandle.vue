<template>
  <div class="dashboard-resize-wrap">
    <div
      class="dashboard-resize-handle"
      :class="{ 'is-dragging': dragging, 'is-armed': armed }"
      role="separator"
      aria-orientation="horizontal"
      :aria-label="t('dashLib.resizeAria')"
      :title="t('dashLib.resizeTitle')"
      tabindex="0"
      @pointerdown="onPointerDown"
      @keydown="onKeydown"
    >
      <span class="resize-pill" aria-hidden="true">
        <span class="resize-bar" />
        <svg class="resize-chevron resize-chevron-up" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
          <path d="M2.5 7.5 6 4l3.5 3.5" />
        </svg>
        <svg class="resize-chevron resize-chevron-down" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
          <path d="M2.5 4.5 6 8l3.5-3.5" />
        </svg>
      </span>
      <span class="resize-hint">{{ dragging ? t('dashLib.resizeDragging') : t('dashLib.resizeIdle') }}</span>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, ref } from 'vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const HOLD_MS = 380;
const MOVE_SLOP = 6;

const emit = defineEmits(['start', 'delta', 'end']);

const dragging = ref(false);
const armed = ref(false);

let pointerId = null;
let startX = 0;
let startY = 0;
let lastY = 0;
let lastClientX = 0;
let lastClientY = 0;
let holdTimer = 0;
let movedBeforeHold = false;

function preventTouchScroll(event) {
  if (event.cancelable) event.preventDefault();
}

function clearHoldTimer() {
  if (holdTimer) {
    window.clearTimeout(holdTimer);
    holdTimer = 0;
  }
}

function removeWindowListeners() {
  window.removeEventListener('pointermove', onWindowPointerMove);
  window.removeEventListener('pointerup', onWindowPointerUp);
  window.removeEventListener('pointercancel', onWindowPointerUp);
  window.removeEventListener('touchmove', preventTouchScroll);
}

function cleanup() {
  clearHoldTimer();
  removeWindowListeners();
  armed.value = false;
  dragging.value = false;
  pointerId = null;
}

function onPointerDown(event) {
  if (pointerId !== null) return;
  if (event.pointerType === 'mouse' && event.button !== 0) return;
  pointerId = event.pointerId;
  startX = lastClientX = event.clientX;
  startY = lastY = lastClientY = event.clientY;
  movedBeforeHold = false;
  armed.value = true;

  window.addEventListener('pointermove', onWindowPointerMove, { passive: false });
  window.addEventListener('pointerup', onWindowPointerUp);
  window.addEventListener('pointercancel', onWindowPointerUp);

  clearHoldTimer();
  holdTimer = window.setTimeout(() => {
    holdTimer = 0;
    if (pointerId === null || movedBeforeHold) return;
    dragging.value = true;
    lastY = lastClientY;
    window.addEventListener('touchmove', preventTouchScroll, { passive: false });
    emit('start');
  }, HOLD_MS);
}

function onWindowPointerMove(event) {
  if (pointerId === null || event.pointerId !== pointerId) return;
  lastClientX = event.clientX;
  lastClientY = event.clientY;

  if (!dragging.value) {
    if (Math.hypot(event.clientX - startX, event.clientY - startY) > MOVE_SLOP) {
      // 长按未完成就移动：不响应拖动
      movedBeforeHold = true;
      cleanup();
    }
    return;
  }

  if (event.cancelable) event.preventDefault();
  const delta = event.clientY - lastY;
  lastY = event.clientY;
  if (delta !== 0) emit('delta', delta);
}

function onWindowPointerUp(event) {
  if (pointerId === null || event.pointerId !== pointerId) return;
  const wasDragging = dragging.value;
  cleanup();
  if (wasDragging) emit('end');
}

function nudge(delta) {
  emit('start');
  emit('delta', delta);
  emit('end');
}

function onKeydown(event) {
  if (event.key === 'ArrowUp') {
    event.preventDefault();
    nudge(-12);
  } else if (event.key === 'ArrowDown') {
    event.preventDefault();
    nudge(12);
  }
}

onBeforeUnmount(cleanup);
</script>

<style scoped>
.dashboard-resize-wrap {
  display: flex;
  justify-content: center;
  padding: 2px 0 2px;
}

.dashboard-resize-handle {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 4px 12px;
  border-radius: var(--md-sys-shape-corner-extra-large);
  color: var(--md-sys-color-on-surface-variant);
  cursor: grab;
  user-select: none;
  touch-action: none;
  transition: background-color 160ms var(--md-sys-motion-easing-emphasized);
}

.dashboard-resize-handle:hover,
.dashboard-resize-handle.is-armed {
  background: color-mix(in srgb, var(--md-sys-color-primary) 8%, transparent);
}

.dashboard-resize-handle.is-dragging {
  cursor: grabbing;
  background: color-mix(in srgb, var(--md-sys-color-primary-container) 78%, transparent);
}

.resize-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  width: 72px;
  height: 24px;
  border-radius: var(--md-sys-shape-corner-full);
  border: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 70%, transparent);
  background: color-mix(in srgb, var(--md-sys-color-surface-container-high) 86%, transparent);
  color: var(--md-sys-color-on-surface-variant);
  transition: width 180ms var(--md-sys-motion-spring-spatial-fast),
    background-color 160ms var(--md-sys-motion-easing-emphasized),
    border-color 160ms var(--md-sys-motion-easing-emphasized),
    transform 160ms var(--md-sys-motion-spring-spatial-fast);
}

.dashboard-resize-handle.is-dragging .resize-pill {
  width: 96px;
  transform: scale(1.06);
  background: var(--md-sys-color-primary-container);
  border-color: color-mix(in srgb, var(--md-sys-color-primary) 55%, transparent);
  color: var(--md-sys-color-on-primary-container);
}

.resize-bar {
  width: 22px;
  height: 3px;
  border-radius: var(--md-sys-shape-corner-full);
  background: currentColor;
  opacity: 0.72;
}

.dashboard-resize-handle.is-dragging .resize-bar {
  width: 32px;
  opacity: 1;
  background: var(--md-sys-color-primary);
}

.resize-chevron {
  width: 10px;
  height: 10px;
  opacity: 0.55;
  animation: resizeChevronFloat 1600ms var(--md-sys-motion-easing-standard) infinite alternate;
}

.resize-chevron-down {
  animation-direction: alternate-reverse;
}

.dashboard-resize-handle.is-dragging .resize-chevron {
  animation: none;
  opacity: 0.9;
}

.resize-hint {
  font-size: 11px;
  line-height: 1.2;
  opacity: 0.68;
  letter-spacing: 0.01em;
}

@keyframes resizeChevronFloat {
  from { transform: translateY(-1px); }
  to { transform: translateY(1px); }
}

@media (prefers-reduced-motion: reduce) {
  .resize-chevron {
    animation: none;
  }
}
</style>
