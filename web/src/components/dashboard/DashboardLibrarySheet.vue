<template>
  <Teleport to="body">
    <section
      v-if="visible"
      class="dashboard-library-sheet"
      :class="{ 'is-expanded': expanded, 'is-collapsed': !expanded }"
      data-dashboard-library-sheet
      :aria-label="t('dashLib.title')"
    >
      <div
        class="library-header"
        role="button"
        tabindex="0"
        :aria-expanded="expanded ? 'true' : 'false'"
        :aria-label="t('dashLib.toggleAria')"
        @pointerdown="onHeaderPointerDown"
        @keydown.enter.prevent="toggle"
        @keydown.space.prevent="toggle"
      >
        <span class="library-handle" aria-hidden="true"><span class="library-handle-bar" /></span>
        <div class="library-title-row">
          <span class="library-title">{{ t('dashLib.title') }}</span>
          <span class="library-count">{{ removedCount }}</span>
          <span class="library-hint">{{ expanded ? t('dashLib.hintExpanded') : t('dashLib.hintCollapsed') }}</span>
          <Icon
            name="chevron-up"
            customClass="library-chevron"
            :class="{ 'is-expanded': expanded }"
          />
        </div>
      </div>

      <div v-show="expanded" class="library-body">
        <div class="library-grid">
          <div
            v-for="item in items"
            :key="item.key"
            class="library-item"
            :class="{
              'is-header-item': item.type === 'header',
              'is-being-dragged': item.key === draggingKey
            }"
            :data-library-item-id="item.key"
            @pointerdown="onItemPointerDown(item, $event)"
          >
            <DashboardLibraryItemPreview
              :item="item"
              :card-context="cardContext"
              :header-preview="headerPreview"
            />
          </div>
        </div>
      </div>
    </section>
  </Teleport>
</template>

<script setup>
import { onBeforeUnmount, ref, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
import DashboardLibraryItemPreview from './DashboardLibraryItemPreview.vue';

const props = defineProps({
  visible: {
    type: Boolean,
    default: false
  },
  items: {
    type: Array,
    default: () => []
  },
  removedCount: {
    type: Number,
    default: 0
  },
  cardContext: {
    type: Object,
    required: true
  },
  headerPreview: {
    type: Object,
    default: () => ({})
  },
  draggingKey: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['tap', 'long-press-start']);

const LONG_PRESS_MS = 300;
const MOVE_SLOP = 8;

const expanded = ref(false);

let candidate = null;
let headerGesture = null;

function toggle() {
  expanded.value = !expanded.value;
}

function cleanupCandidate() {
  if (!candidate) return;
  window.clearTimeout(candidate.timer);
  window.removeEventListener('pointermove', onCandidateMove);
  window.removeEventListener('pointerup', onCandidateUp);
  window.removeEventListener('pointercancel', onCandidateUp);
  candidate = null;
}

function cleanupHeaderGesture() {
  if (!headerGesture) return;
  window.removeEventListener('pointermove', onHeaderMove);
  window.removeEventListener('pointerup', onHeaderUp);
  window.removeEventListener('pointercancel', onHeaderUp);
  headerGesture = null;
}

function onItemPointerDown(item, event) {
  if (event.pointerType === 'mouse' && event.button !== 0) return;
  if (props.draggingKey) return;
  cleanupCandidate();
  const itemEl = event.currentTarget;
  candidate = {
    item,
    pointerId: event.pointerId,
    startX: event.clientX,
    startY: event.clientY,
    lastX: event.clientX,
    lastY: event.clientY,
    moved: false,
    longPressed: false,
    itemEl,
    timer: 0
  };
  window.addEventListener('pointermove', onCandidateMove);
  window.addEventListener('pointerup', onCandidateUp);
  window.addEventListener('pointercancel', onCandidateUp);
  candidate.timer = window.setTimeout(() => {
    if (!candidate || candidate.moved || candidate.longPressed) return;
    const active = candidate;
    active.longPressed = true;
    const rect = active.itemEl.getBoundingClientRect();
    const info = {
      pointerId: active.pointerId,
      clientX: active.lastX,
      clientY: active.lastY,
      rect: {
        left: rect.left,
        top: rect.top,
        width: rect.width,
        height: rect.height
      }
    };
    cleanupCandidate();
    emit('long-press-start', active.item, info);
  }, LONG_PRESS_MS);
}

function onCandidateMove(event) {
  if (!candidate || event.pointerId !== candidate.pointerId) return;
  candidate.lastX = event.clientX;
  candidate.lastY = event.clientY;
  const distance = Math.hypot(event.clientX - candidate.startX, event.clientY - candidate.startY);
  if (distance > MOVE_SLOP) {
    candidate.moved = true;
    cleanupCandidate();
  }
}

function onCandidateUp(event) {
  if (!candidate || event.pointerId !== candidate.pointerId) return;
  const active = candidate;
  const isTap = !active.moved && !active.longPressed;
  cleanupCandidate();
  if (isTap) emit('tap', active.item);
}

function onHeaderPointerDown(event) {
  if (event.pointerType === 'mouse' && event.button !== 0) return;
  cleanupHeaderGesture();
  headerGesture = {
    pointerId: event.pointerId,
    startX: event.clientX,
    startY: event.clientY,
    moved: false,
    startExpanded: expanded.value
  };
  window.addEventListener('pointermove', onHeaderMove);
  window.addEventListener('pointerup', onHeaderUp);
  window.addEventListener('pointercancel', onHeaderUp);
}

function onHeaderMove(event) {
  if (!headerGesture || event.pointerId !== headerGesture.pointerId) return;
  const dy = event.clientY - headerGesture.startY;
  const dx = event.clientX - headerGesture.startX;
  if (Math.hypot(dx, dy) > 6) headerGesture.moved = true;
  if (dy < -24 && !expanded.value) expanded.value = true;
  else if (dy > 24 && expanded.value) expanded.value = false;
}

function onHeaderUp(event) {
  if (!headerGesture || event.pointerId !== headerGesture.pointerId) return;
  const wasTap = !headerGesture.moved;
  cleanupHeaderGesture();
  if (wasTap) toggle();
}

watch(
  () => props.visible,
  visible => {
    if (visible) expanded.value = false;
    else {
      expanded.value = false;
      cleanupCandidate();
      cleanupHeaderGesture();
    }
  }
);

watch(
  () => props.draggingKey,
  key => {
    if (key) expanded.value = false;
  }
);

watch(
  () => props.items.length,
  length => {
    if (!length) expanded.value = false;
  }
);

onBeforeUnmount(() => {
  cleanupCandidate();
  cleanupHeaderGesture();
});
</script>

<style scoped>
.dashboard-library-sheet {
  position: fixed;
  left: 50%;
  bottom: 12px;
  z-index: 76;
  display: flex;
  flex-direction: column;
  transform: translateX(-50%);
  width: min(360px, calc(100vw - 32px));
  height: calc(64px + env(safe-area-inset-bottom, 0px));
  border-radius: 26px;
  border: 1px solid color-mix(in srgb, var(--md-sys-color-on-surface) 14%, transparent);
  background: color-mix(in srgb, var(--md-sys-color-surface-container-high) 78%, transparent);
  color: var(--md-sys-color-on-surface);
  box-shadow:
    var(--md-sys-elevation-level3),
    inset 0 1px 0 color-mix(in srgb, white 34%, transparent);
  -webkit-backdrop-filter: blur(24px) saturate(1.55);
  backdrop-filter: blur(24px) saturate(1.55);
  overflow: hidden;
  transition:
    width 280ms var(--md-sys-motion-easing-emphasized),
    height 320ms var(--md-sys-motion-spring-spatial-default),
    border-radius 240ms var(--md-sys-motion-easing-emphasized);
}

.dashboard-library-sheet.is-expanded {
  width: min(900px, calc(100vw - 24px));
  height: min(72vh, 640px);
  border-radius: 28px;
}

.library-header {
  flex-shrink: 0;
  padding: 6px 18px 10px;
  cursor: grab;
  user-select: none;
  touch-action: none;
}

.library-header:active {
  cursor: grabbing;
}

.library-handle {
  display: flex;
  justify-content: center;
  padding: 2px 0 6px;
}

.library-handle-bar {
  display: block;
  width: 38px;
  height: 4px;
  border-radius: var(--md-sys-shape-corner-full);
  background: color-mix(in srgb, var(--md-sys-color-on-surface-variant) 46%, transparent);
}

.library-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 24px;
}

.library-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--md-sys-color-on-surface);
  letter-spacing: 0.01em;
}

.library-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 20px;
  padding: 0 7px;
  border-radius: var(--md-sys-shape-corner-full);
  background: var(--md-sys-color-primary-container);
  color: var(--md-sys-color-on-primary-container);
  font-size: 11.5px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.library-hint {
  margin-left: auto;
  font-size: 11.5px;
  color: var(--md-sys-color-on-surface-variant);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.library-chevron {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  color: var(--md-sys-color-on-surface-variant);
  transition: transform 220ms var(--md-sys-motion-spring-spatial-fast);
}

.library-chevron.is-expanded {
  transform: rotate(180deg);
}

.library-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 2px 16px calc(18px + env(safe-area-inset-bottom, 0px));
  scrollbar-width: thin;
}

.library-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  align-items: start;
}

@media (min-width: 640px) {
  .library-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (min-width: 1100px) {
  .library-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

.library-item {
  position: relative;
  min-width: 0;
  border-radius: var(--app-shape-bento);
  cursor: grab;
  user-select: none;
  touch-action: pan-y;
  transition: opacity 160ms var(--md-sys-motion-easing-emphasized),
    transform 160ms var(--md-sys-motion-spring-spatial-fast);
}

.library-item:hover {
  transform: translateY(-1px);
}

.library-item:active {
  cursor: grabbing;
}

.library-item.is-header-item {
  grid-column: 1 / -1;
}

.library-item.is-being-dragged {
  opacity: 0;
  pointer-events: none;
}

@media (prefers-reduced-transparency: reduce) {
  .dashboard-library-sheet {
    -webkit-backdrop-filter: none;
    backdrop-filter: none;
    background: var(--md-sys-color-surface-container-high);
  }
}

@supports not ((backdrop-filter: blur(1px)) or (-webkit-backdrop-filter: blur(1px))) {
  .dashboard-library-sheet {
    background: var(--md-sys-color-surface-container-high);
  }
}
</style>
