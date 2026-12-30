<template>
  <Teleport to="body">
    <div class="cover-editor-root" role="dialog" aria-modal="true" :aria-label="t('dashboard.editCover')">
      <div class="cover-editor-backdrop" @click="requestClose" />

      <div class="cover-editor-panel" @click.stop @pointerdown.stop>
        <div class="cover-editor-header">
          <button
            type="button"
            class="cover-editor-back"
            :aria-label="t('coverEditor.backAndSaveAria')"
            :title="t('coverEditor.backAndSaveTitle')"
            :disabled="busy"
            @click="requestClose"
          >
            <Icon name="chevron-left" customClass="w-4 h-4" />
          </button>
          <div class="min-w-0 flex-1">
            <h3 class="cover-editor-title">{{ t('dashboard.editCover') }}</h3>
            <p class="cover-editor-subtitle">{{ t('coverEditor.subtitle') }}</p>
          </div>
        </div>

        <div
          ref="previewRef"
          class="cover-preview"
          :class="{ 'is-empty': !hasCover, 'is-busy': busy, 'is-page-background': usePageBackground }"
          @pointerdown="onPointerDown"
          @pointermove="onPointerMove"
          @pointerup="onPointerUp"
          @pointercancel="onPointerUp"
          @wheel.prevent="onWheel"
          @dblclick="onResetCrop"
        >
          <template v-if="hasCover">
            <video
              v-if="isVideo"
              :key="mediaSrc"
              :src="mediaSrc"
              :poster="cover"
              class="cover-preview-image"
              :style="imageStyle"
              :loop="playback === 'loop'"
              autoplay
              muted
              playsinline
              draggable="false"
            />
            <img
              v-else
              :src="isAnimated && mediaSrc ? mediaSrc : cover"
              :alt="t('coverEditor.previewAlt')"
              class="cover-preview-image"
              :style="imageStyle"
              draggable="false"
            />
          </template>
          <div v-else class="cover-preview-empty">
            <span class="cover-preview-empty-title">{{ t('coverEditor.emptyTitle') }}</span>
            <span class="cover-preview-empty-hint">{{ t('coverEditor.emptyHint') }}</span>
          </div>

          <div v-if="hasCover && !usePageBackground" class="cover-preview-gradient" aria-hidden="true" />

          <div v-if="busy" class="cover-preview-busy">
            <UiLoadingIndicator size="md" :label="t('common.processing')" />
            <span>{{ t('coverEditor.processingImage') }}</span>
          </div>
        </div>

        <div class="cover-zoom-row">
          <span class="cover-zoom-label">{{ t('coverEditor.zoom') }}</span>
          <input
            class="cover-zoom-range"
            type="range"
            :min="COVER_ZOOM_MIN"
            :max="COVER_ZOOM_MAX"
            step="0.01"
            :value="normalizedCrop.zoom"
            :disabled="!hasCover || busy"
            :aria-label="t('coverEditor.zoomAria')"
            @input="onZoomInput"
          />
          <span class="cover-zoom-value num-tabular">{{ Math.round(normalizedCrop.zoom * 100) }}%</span>
        </div>

        <div class="cover-editor-row cover-editor-primary-row">
          <UiButton variant="tonal" size="sm" :disabled="busy" customClass="flex-1" @click="requestCancel">
            {{ t('common.cancel') }}
          </UiButton>
          <UiButton variant="outlined" size="sm" :disabled="busy" customClass="flex-1" @click="pickFile">
            {{ t('coverEditor.reselect') }}
          </UiButton>
          <UiButton variant="primary" size="sm" :disabled="busy" customClass="flex-1" @click="requestClose">
            <template #prefix>
              <Icon name="check" customClass="w-4 h-4 shrink-0" />
            </template>
            {{ t('common.ok') }}
          </UiButton>
        </div>

        <div v-if="showPlaybackRow" class="cover-playback-row" role="group" :aria-label="t('coverEditor.playbackLabel')">
          <span class="cover-playback-label">{{ t('coverEditor.playbackLabel') }}</span>
          <div class="cover-playback-options">
            <button
              type="button"
              class="cover-playback-option"
              :class="{ 'is-selected': playback === 'once' }"
              :aria-pressed="playback === 'once'"
              :disabled="busy"
              @click="$emit('update:playback', 'once')"
            >
              {{ t('coverEditor.playOnce') }}
            </button>
            <button
              type="button"
              class="cover-playback-option"
              :class="{ 'is-selected': playback === 'loop' }"
              :aria-pressed="playback === 'loop'"
              :disabled="busy"
              @click="$emit('update:playback', 'loop')"
            >
              {{ t('coverEditor.playLoop') }}
            </button>
          </div>
        </div>

        <div class="cover-editor-row cover-editor-secondary-row">
          <div class="cover-monet-row">
            <span class="cover-monet-label">{{ t('settings.dynamicColor') }}</span>
            <UiSwitch
              size="sm"
              :model-value="monet"
              :disabled="busy || !hasCover"
              :aria-label="t('settings.dynamicColor')"
              @update:model-value="$emit('update:monet', $event)"
            />
          </div>
          <UiButton
            variant="outlined"
            size="sm"
            :disabled="busy || !hasCover"
            customClass="shrink-0"
            @click="$emit('restore-default')"
          >
            {{ t('coverEditor.restoreDefault') }}
          </UiButton>
        </div>

        <input
          ref="fileInputRef"
          type="file"
          accept="image/*,video/*"
          class="hidden"
          @change="onFileChange"
        />
      </div>
    </div>
  </Teleport>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiSwitch from '@/components/ui/UiSwitch.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
import {
  COVER_KINDS,
  COVER_ZOOM_MAX,
  COVER_ZOOM_MIN,
  DEFAULT_COVER_CROP,
  coverImageStyle,
  normalizeCoverCrop,
  panCoverCrop,
  zoomCoverCrop
} from '@/utils/dashboardCover.js';

const props = defineProps({
  cover: {
    type: String,
    default: ''
  },
  crop: {
    type: Object,
    default: () => ({ ...DEFAULT_COVER_CROP })
  },
  monet: {
    type: Boolean,
    default: false
  },
  busy: {
    type: Boolean,
    default: false
  },
  kind: {
    type: String,
    default: COVER_KINDS.STATIC
  },
  playback: {
    type: String,
    default: 'loop'
  },
  mediaSrc: {
    type: String,
    default: ''
  },
  usePageBackground: {
    type: Boolean,
    default: false
  }
});

const emit = defineEmits(['update:crop', 'update:monet', 'update:playback', 'close-save', 'cancel', 'file', 'restore-default']);

const previewRef = ref(null);
const fileInputRef = ref(null);
const videoRef = ref(null);

const hasStaticCover = computed(() => typeof props.cover === 'string' && props.cover.startsWith('data:image/'));
const hasDynamicMedia = computed(() =>
  props.kind !== COVER_KINDS.STATIC && typeof props.mediaSrc === 'string' && props.mediaSrc.length > 0
);
const hasCover = computed(() => hasStaticCover.value || hasDynamicMedia.value);
const isVideo = computed(() => props.kind === COVER_KINDS.VIDEO && hasDynamicMedia.value);
const isAnimated = computed(() => props.kind === COVER_KINDS.ANIMATED && hasDynamicMedia.value);
const showPlaybackRow = computed(() => props.kind !== COVER_KINDS.STATIC && hasDynamicMedia.value && props.kind === COVER_KINDS.VIDEO);
const normalizedCrop = computed(() => normalizeCoverCrop(props.crop));
const imageStyle = computed(() => coverImageStyle(normalizedCrop.value));

const pointers = new Map();
let pinchStart = null;

function requestClose() {
  if (props.busy) return;
  emit('close-save');
}

function requestCancel() {
  if (props.busy) return;
  emit('cancel');
}

function pickFile() {
  if (props.busy) return;
  const input = fileInputRef.value;
  if (!input) return;
  input.value = '';
  input.click();
}

function onFileChange(event) {
  const file = event.target?.files?.[0];
  if (event.target) event.target.value = '';
  if (file) emit('file', file);
}

function onZoomInput(event) {
  if (!hasCover.value || props.busy) return;
  const zoom = Number(event.target.value);
  emit('update:crop', zoomCoverCrop(normalizedCrop.value, zoom / normalizedCrop.value.zoom));
}

function onResetCrop() {
  if (!hasCover.value || props.busy) return;
  emit('update:crop', { ...DEFAULT_COVER_CROP });
}

function onWheel(event) {
  if (!hasCover.value || props.busy) return;
  const delta = Number(event.deltaY) || 0;
  const factor = Math.exp(-delta * 0.0015);
  emit('update:crop', zoomCoverCrop(normalizedCrop.value, factor));
}

function pointerDistance() {
  const list = [...pointers.values()];
  if (list.length < 2) return 0;
  return Math.hypot(list[0].x - list[1].x, list[0].y - list[1].y);
}

function onPointerDown(event) {
  if (!hasCover.value || props.busy) return;
  if (event.pointerType === 'mouse' && event.button !== 0) return;
  event.currentTarget.setPointerCapture?.(event.pointerId);
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
  if (pointers.size === 2) {
    pinchStart = { dist: Math.max(1, pointerDistance()), zoom: normalizedCrop.value.zoom };
  }
}

function onPointerMove(event) {
  if (!hasCover.value || props.busy) return;
  const previous = pointers.get(event.pointerId);
  if (!previous) return;
  const next = { x: event.clientX, y: event.clientY };
  pointers.set(event.pointerId, next);

  if (pointers.size === 1) {
    const dx = next.x - previous.x;
    const dy = next.y - previous.y;
    if (!dx && !dy) return;
    const rect = previewRef.value?.getBoundingClientRect();
    if (!rect) return;
    emit('update:crop', panCoverCrop(normalizedCrop.value, dx, dy, rect.width, rect.height));
    return;
  }

  if (pointers.size === 2 && pinchStart) {
    const distance = pointerDistance();
    const factor = distance / pinchStart.dist;
    const zoom = Math.min(COVER_ZOOM_MAX, Math.max(COVER_ZOOM_MIN, pinchStart.zoom * factor));
    emit('update:crop', { ...normalizedCrop.value, zoom });
  }
}

function onPointerUp(event) {
  if (!pointers.has(event.pointerId)) return;
  pointers.delete(event.pointerId);
  if (pointers.size < 2) pinchStart = null;
  if (pointers.size === 0) pinchStart = null;
}

function onEscape(event) {
  if (event.key !== 'Escape') return;
  if (props.busy) return;
  event.preventDefault();
  event.stopPropagation();
  emit('close-save');
}

watch(
  () => [props.playback, props.mediaSrc, props.kind],
  () => {
    const video = videoRef.value;
    if (!video) return;
    if (props.playback === 'loop' && video.ended) {
      try { video.currentTime = 0; } catch { /* ignore */ }
      const played = video.play?.();
      if (played && typeof played.catch === 'function') played.catch(() => {});
    }
  },
  { flush: 'post' }
);

onMounted(() => {
  document.addEventListener('keydown', onEscape, true);
});

onBeforeUnmount(() => {
  document.removeEventListener('keydown', onEscape, true);
  pointers.clear();
  pinchStart = null;
});
</script>

<style scoped>
.cover-editor-root {
  position: fixed;
  inset: 0;
  z-index: 96;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
}

.cover-editor-backdrop {
  position: absolute;
  inset: 0;
  background: var(--md-sys-color-scrim);
  -webkit-backdrop-filter: blur(3px);
  backdrop-filter: blur(3px);
}

.cover-editor-panel {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  gap: 12px;
  width: min(620px, 100%);
  max-height: calc(100dvh - 32px);
  overflow-y: auto;
  padding: 18px;
  border-radius: var(--md-sys-shape-corner-extra-large-increased);
  border: 1px solid color-mix(in srgb, var(--md-sys-color-on-surface) 12%, transparent);
  background: var(--md-sys-color-surface-container-high);
  color: var(--md-sys-color-on-surface);
  box-shadow: var(--md-sys-elevation-level3);
}

.cover-editor-header {
  display: flex;
  align-items: center;
  gap: 10px;
}

.cover-editor-back {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  padding: 0;
  border: 0;
  border-radius: var(--md-sys-shape-corner-full);
  background: transparent;
  color: var(--md-sys-color-on-surface-variant);
  cursor: pointer;
  transition: background-color 150ms var(--md-sys-motion-easing-emphasized);
}

.cover-editor-back:hover {
  background: var(--md-sys-color-surface-container-highest);
}

.cover-editor-title {
  font-size: 18px;
  font-weight: 700;
  line-height: 1.25;
  color: var(--md-sys-color-on-surface);
}

.cover-editor-subtitle {
  margin-top: 2px;
  font-size: 12px;
  color: var(--md-sys-color-on-surface-variant);
}

.cover-preview {
  position: relative;
  width: 100%;
  aspect-ratio: 16 / 7;
  min-height: 160px;
  border-radius: var(--app-shape-bento);
  overflow: hidden;
  background: #0c182b;
  touch-action: none;
  user-select: none;
  cursor: grab;
}

.cover-preview:active {
  cursor: grabbing;
}

.cover-preview.is-empty {
  cursor: default;
}

.cover-preview.is-page-background {
  background: var(--md-sys-color-surface);
}

.cover-preview-image {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  pointer-events: none;
  will-change: transform;
}

.cover-preview-gradient {
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0.32) 0%, transparent 38%, rgba(0, 0, 0, 0.42) 100%);
}

.cover-preview-empty {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 16px;
  text-align: center;
  background:
    radial-gradient(circle at 78% 18%, rgba(99, 102, 241, 0.45), transparent 52%),
    linear-gradient(150deg, #1d2b4d 0%, #0c182b 100%);
  color: #ffffff;
}

.cover-preview-empty-title {
  font-size: 15px;
  font-weight: 700;
}

.cover-preview-empty-hint {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.72);
}

.cover-preview-busy {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  background: rgba(12, 24, 43, 0.6);
  color: #ffffff;
  font-size: 12.5px;
  font-weight: 600;
  -webkit-backdrop-filter: blur(4px);
  backdrop-filter: blur(4px);
}

.cover-zoom-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 2px;
}

.cover-zoom-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--md-sys-color-on-surface-variant);
}

.cover-zoom-range {
  flex: 1;
  min-width: 0;
  accent-color: var(--md-sys-color-primary);
}

.cover-zoom-value {
  width: 46px;
  text-align: right;
  font-size: 12px;
  font-weight: 600;
  color: var(--md-sys-color-on-surface-variant);
}

.cover-editor-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.cover-editor-secondary-row {
  align-items: stretch;
}

.cover-playback-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 40px;
  padding: 4px 6px 4px 16px;
  border-radius: var(--md-sys-shape-corner-full);
  border: 1px solid var(--md-sys-color-outline-variant);
  background: var(--md-sys-color-surface-container);
}

.cover-playback-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--md-sys-color-on-surface-variant);
  white-space: nowrap;
}

.cover-playback-options {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.cover-playback-option {
  min-height: 30px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--md-sys-shape-corner-full);
  background: transparent;
  color: var(--md-sys-color-on-surface);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 150ms var(--md-sys-motion-easing-emphasized), color 150ms var(--md-sys-motion-easing-emphasized);
}

.cover-playback-option.is-selected {
  background: var(--md-sys-color-primary);
  color: var(--md-sys-color-on-primary);
}

.cover-playback-option:disabled {
  cursor: default;
  opacity: 0.6;
}

.cover-monet-row {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 40px;
  padding: 0 6px 0 16px;
  border-radius: var(--md-sys-shape-corner-full);
  border: 1px solid var(--md-sys-color-outline-variant);
  background: var(--md-sys-color-surface-container);
}

.cover-monet-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--md-sys-color-on-surface);
  white-space: nowrap;
}

@media (max-width: 480px) {
  .cover-editor-panel {
    padding: 14px;
    gap: 10px;
  }

  .cover-editor-row {
    gap: 8px;
  }

  .cover-monet-row {
    padding-left: 12px;
  }
}
</style>
