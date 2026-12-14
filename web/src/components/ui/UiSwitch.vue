<template>
  <button
    :id="id || undefined"
    type="button"
    role="switch"
    :aria-checked="modelValue"
    :aria-label="ariaLabel || undefined"
    :aria-labelledby="ariaLabelledby || undefined"
    :disabled="disabled"
    :class="['m3-switch inline-flex shrink-0 cursor-pointer select-none', sizeClass, modelValue ? 'm3-switch--on' : '']"
    :style="trackStyle"
    @click="$emit('update:modelValue', !modelValue)"
  >
    <span
      aria-hidden="true"
      class="m3-switch__state md-state-layer absolute inset-0 rounded-[var(--md-sys-shape-corner-full)]"
    />
    <span
      aria-hidden="true"
      class="m3-switch__handle"
      :style="handleStyle"
    >
      <svg
        v-if="icons"
        viewBox="0 0 24 24"
        class="w-full h-full p-[3px]"
        :class="modelValue ? 'text-[var(--md-sys-color-on-primary-container)]' : 'text-[var(--md-sys-color-surface-container-highest)]'"
        fill="none"
        stroke="currentColor"
        stroke-width="3"
        stroke-linecap="round"
        stroke-linejoin="round"
      >
        <path v-if="modelValue" d="M5 12.5 10 17.5 19 6.5" />
        <path v-else d="M7 7l10 10M17 7 7 17" />
      </svg>
    </span>
  </button>
</template>

<script setup>
import { computed } from 'vue';

/**
 * M3 Switch
 *
 * 轨道 52×32、手柄未选中 24 / 选中 28，选中轨道走 primary，
 * 未选中轨道 surface-container-highest + 2px outline 描边。
 */
const props = defineProps({
  id: {
    type: String,
    default: ''
  },
  modelValue: {
    type: Boolean,
    default: false
  },
  size: {
    type: String,
    default: 'md' // 'sm' | 'md'
  },
  icons: {
    type: Boolean,
    default: false
  },
  disabled: {
    type: Boolean,
    default: false
  },
  ariaLabel: {
    type: String,
    default: ''
  },
  ariaLabelledby: {
    type: String,
    default: ''
  }
});

defineEmits(['update:modelValue']);

const GEO = {
  md: { w: 52, h: 32, offW: 24, onW: 28, offL: 6, onL: 20 },
  sm: { w: 40, h: 24, offW: 18, onW: 20, offL: 5, onL: 16 }
};

const geo = computed(() => GEO[props.size] || GEO.md);

const sizeClass = computed(() => (props.size === 'sm' ? 'm3-switch--sm' : 'm3-switch--md'));

const trackStyle = computed(() => ({
  width: `${geo.value.w}px`,
  height: `${geo.value.h}px`
}));

const handleStyle = computed(() => ({
  width: `${props.modelValue ? geo.value.onW : geo.value.offW}px`,
  height: `${props.modelValue ? geo.value.onW : geo.value.offW}px`,
  left: `${props.modelValue ? geo.value.onL : geo.value.offL}px`
}));
</script>

<style scoped>
.m3-switch {
  position: relative;
  align-items: center;
  border-radius: var(--md-sys-shape-corner-full);
  border: 2px solid var(--md-sys-color-outline);
  background-color: var(--md-sys-color-surface-container-highest);
  transition:
    background-color var(--md-sys-motion-duration-short4) var(--md-sys-motion-easing-emphasized),
    border-color var(--md-sys-motion-duration-short4) var(--md-sys-motion-easing-emphasized);
}

.m3-switch--on {
  border-color: transparent;
  background-color: var(--md-sys-color-primary);
}

.m3-switch__state {
  color: var(--md-sys-color-on-surface);
}

.m3-switch__handle {
  position: absolute;
  top: 50%;
  translate: 0 -50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--md-sys-shape-corner-full);
  background-color: var(--md-sys-color-outline);
  transition:
    width var(--md-sys-motion-duration-short4) var(--md-sys-motion-spring-spatial-fast),
    left var(--md-sys-motion-duration-short4) var(--md-sys-motion-spring-spatial-fast),
    height var(--md-sys-motion-duration-short4) var(--md-sys-motion-spring-spatial-fast),
    background-color var(--md-sys-motion-duration-short4) var(--md-sys-motion-easing-emphasized);
}

.m3-switch--on .m3-switch__handle {
  background-color: var(--md-sys-color-on-primary);
}

.m3-switch:disabled {
  cursor: not-allowed;
  opacity: var(--md-sys-state-disabled-content-opacity);
}
</style>
