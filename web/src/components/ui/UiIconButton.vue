<template>
  <button
    v-ripple
    :type="type"
    :disabled="disabled"
    :aria-label="ariaLabel || undefined"
    :aria-labelledby="ariaLabelledby || undefined"
    :aria-pressed="toggle ? selected : undefined"
    :title="title || undefined"
    :class="[
      'md-state-layer inline-flex items-center justify-center shrink-0 cursor-pointer select-none',
      'transition-[background-color,color,border-color] duration-150',
      shapeClass,
      sizeClasses.box,
      variantClasses,
      customClass
    ]"
  >
    <slot />
  </button>
</template>

<script setup>
import { computed } from 'vue';

/**
 * M3 图标按钮
 *
 * 变体：standard / filled / tonal / outlined（+ 应用扩展 danger）
 * 尺寸：xsmall 32 / small 40 / medium 48 / large 56
 * toggle 为 true 时按 aria-pressed 切换，选中态走「filled」配色。
 */
const props = defineProps({
  variant: {
    type: String,
    default: 'standard' // 'standard' | 'filled' | 'tonal' | 'outlined' | 'danger'
  },
  size: {
    type: String,
    default: 'small' // 'xsmall' | 'small' | 'medium' | 'large'
  },
  shape: {
    type: String,
    default: 'round' // 'round' | 'square'
  },
  type: {
    type: String,
    default: 'button'
  },
  toggle: {
    type: Boolean,
    default: false
  },
  selected: {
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
  },
  title: {
    type: String,
    default: ''
  },
  customClass: {
    type: String,
    default: ''
  }
});

const SIZE_MAP = {
  xsmall: 'w-8 h-8',
  small: 'w-10 h-10',
  medium: 'w-12 h-12',
  large: 'w-14 h-14'
};

const sizeClasses = computed(() => ({
  box: SIZE_MAP[props.size] || SIZE_MAP.small
}));

const shapeClass = computed(() =>
  props.shape === 'square'
    ? 'rounded-[var(--md-sys-shape-corner-medium)]'
    : 'rounded-[var(--md-sys-shape-corner-full)]'
);

const VARIANT_CLASSES = {
  standard: 'bg-transparent text-[var(--md-sys-color-on-surface-variant)]',
  filled: 'bg-[var(--md-sys-color-primary)] text-[var(--md-sys-color-on-primary)]',
  tonal: 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]',
  outlined: 'bg-transparent text-[var(--md-sys-color-on-surface-variant)] border border-[var(--md-sys-color-outline-variant)]',
  danger: 'bg-[var(--md-sys-color-error)] text-[var(--md-sys-color-on-error)]'
};

const variantClasses = computed(() => {
  if (props.toggle && props.selected) {
    return props.variant === 'tonal'
      ? VARIANT_CLASSES.tonal
      : VARIANT_CLASSES.filled;
  }
  return VARIANT_CLASSES[props.variant] || VARIANT_CLASSES.standard;
});
</script>

<style scoped>
button:disabled {
  background-color: transparent;
  color: color-mix(in srgb, var(--md-sys-color-on-surface) 38%, transparent);
  border-color: transparent;
  cursor: not-allowed;
}
</style>
