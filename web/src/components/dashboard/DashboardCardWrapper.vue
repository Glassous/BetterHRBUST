<template>
  <div
    class="dashboard-card-slot relative"
    :class="{
      'is-customizing': customizing,
      'is-removing': removing,
      'is-dragging': dragging,
      'is-placeholder': placeholder
    }"
    :data-card-id="cardId"
  >
    <div class="dashboard-card-content" :style="wobbleStyle">
      <slot />
    </div>

    <div
      v-if="customizing && !removing && !placeholder"
      class="dashboard-edit-outline"
      aria-hidden="true"
    />

    <button
      v-if="customizing && !removing && !placeholder"
      type="button"
      class="dashboard-card-remove"
      :aria-label="t('dashCard.removeWidget')"
      :title="t('dashCard.removeWidget')"
      @pointerdown.stop
      @click.stop="$emit('remove')"
    >
      <Icon name="x" customClass="w-3.5 h-3.5" />
    </button>
  </div>
</template>

<script setup>
import { computed } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({
  cardId: {
    type: String,
    required: true
  },
  customizing: {
    type: Boolean,
    default: false
  },
  removing: {
    type: Boolean,
    default: false
  },
  dragging: {
    type: Boolean,
    default: false
  },
  placeholder: {
    type: Boolean,
    default: false
  },
  wobbleDuration: {
    type: Number,
    default: 3400
  },
  wobbleDelay: {
    type: Number,
    default: 0
  }
});

defineEmits(['remove']);

const wobbleStyle = computed(() => {
  if (!props.customizing) return undefined;
  return {
    animationDuration: `${Math.max(2000, props.wobbleDuration)}ms`,
    animationDelay: `${props.wobbleDelay}ms`
  };
});
</script>

<style scoped>
.dashboard-card-slot {
  position: relative;
  min-width: 0;
}

.dashboard-card-content {
  position: relative;
  z-index: 1;
  transition: opacity 160ms var(--md-sys-motion-easing-emphasized),
    transform 180ms var(--md-sys-motion-easing-emphasized);
}

.dashboard-card-slot.is-customizing {
  cursor: grab;
  touch-action: pan-y;
}

.dashboard-card-slot.is-customizing .dashboard-card-content {
  pointer-events: none;
  user-select: none;
}

.dashboard-card-slot.is-dragging {
  cursor: grabbing;
}

.dashboard-card-slot.is-customizing:not(.is-dragging):not(.is-placeholder):not(.is-removing) .dashboard-card-content {
  animation: dashboardCardWobble 3600ms var(--md-sys-motion-easing-standard) infinite alternate;
}

.dashboard-card-slot.is-dragging .dashboard-card-content,
.dashboard-card-slot.is-placeholder .dashboard-card-content {
  opacity: 0;
  pointer-events: none;
}

.dashboard-card-slot.is-dragging::before,
.dashboard-card-slot.is-placeholder::before {
  content: "";
  position: absolute;
  inset: 0;
  z-index: 0;
  border-radius: var(--app-shape-bento);
  border: 2px dashed var(--md-sys-color-primary);
  background: color-mix(in srgb, var(--md-sys-color-primary) 8%, transparent);
  pointer-events: none;
}

.dashboard-edit-outline {
  position: absolute;
  inset: -5px;
  z-index: 4;
  border-radius: calc(var(--app-shape-bento) + 4px);
  border: 1.5px solid color-mix(in srgb, var(--md-sys-color-primary) 52%, transparent);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--md-sys-color-primary) 10%, transparent);
  pointer-events: none;
}

.dashboard-card-remove {
  position: absolute;
  top: -9px;
  right: -9px;
  z-index: 12;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  padding: 0;
  border-radius: var(--md-sys-shape-corner-full);
  border: 1px solid color-mix(in srgb, var(--md-sys-color-outline-variant) 70%, transparent);
  background: var(--md-sys-color-error-container);
  color: var(--md-sys-color-on-error-container);
  box-shadow: var(--md-sys-elevation-level2);
  cursor: pointer;
  transition: transform 160ms var(--md-sys-motion-spring-spatial-fast),
    background-color 160ms var(--md-sys-motion-easing-emphasized);
}

.dashboard-card-remove:hover {
  transform: scale(1.08);
}

.dashboard-card-remove:active {
  transform: scale(0.92);
}

.dashboard-card-slot.is-removing .dashboard-card-content {
  animation: none;
  opacity: 0;
  transform: scale(0.78) translateY(14px);
  transition: opacity 180ms var(--md-sys-motion-easing-emphasized-accelerate),
    transform 180ms var(--md-sys-motion-easing-emphasized-accelerate);
}

.dashboard-card-slot.is-removing .dashboard-edit-outline,
.dashboard-card-slot.is-removing .dashboard-card-remove {
  opacity: 0;
  pointer-events: none;
}

@keyframes dashboardCardWobble {
  from { transform: rotate(-0.32deg); }
  to { transform: rotate(0.32deg); }
}

@media (prefers-reduced-motion: reduce) {
  .dashboard-card-slot.is-customizing .dashboard-card-content {
    animation: none !important;
  }
}
</style>
