<template>
  <button
    v-ripple
    :type="type"
    :disabled="disabled || loading"
    :aria-busy="loading || undefined"
    :class="[
      'md-state-layer inline-flex items-center justify-center whitespace-nowrap cursor-pointer select-none',
      'rounded-[var(--md-sys-shape-corner-full)] font-medium',
      'transition-[background-color,color,border-color,box-shadow] duration-150',
      sizeClasses,
      variantClasses,
      block ? 'w-full' : '',
      customClass
    ]"
    :style="{ letterSpacing: 'var(--md-sys-typescale-label-large-tracking)' }"
    @click="$emit('click', $event)"
  >
    <UiLoadingIndicator
      v-if="loading"
      :size="sizeSpec.loader"
      :label="loadingLabel || t('common.processing')"
      customClass="shrink-0"
    />
    <slot name="prefix" />
    <slot />
    <slot name="suffix" />
  </button>
</template>

<script setup>
import { computed } from 'vue';
import UiLoadingIndicator from './UiLoadingIndicator.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

/**
 * M3E 按钮
 *
 * 变体：filled / tonal / elevated / outlined / text（+ 应用扩展 danger）
 * 尺寸：xsmall 32 / small 40 / medium 48 / large 56 / xlarge 64
 * 旧值映射：primary→filled、secondary→tonal、outline→outlined、ghost→text
 * 加载态统一使用 M3E 七形状变形指示器（与全站加载动画一致）。
 */
const props = defineProps({
  variant: {
    type: String,
    default: 'primary' // 'primary' | 'secondary' | 'outline' | 'ghost' | 'danger' | 'filled' | 'tonal' | 'elevated' | 'outlined' | 'text'
  },
  size: {
    type: String,
    default: 'md' // 'sm' | 'md' | 'lg' | 'xsmall' | 'small' | 'medium' | 'large' | 'xlarge'
  },
  type: {
    type: String,
    default: 'button'
  },
  block: {
    type: Boolean,
    default: false
  },
  disabled: {
    type: Boolean,
    default: false
  },
  loading: {
    type: Boolean,
    default: false
  },
  loadingLabel: {
    type: String,
    default: ''
  },
  customClass: {
    type: String,
    default: ''
  }
});

defineEmits(['click']);

const SIZE_MAP = {
  xsmall: { cls: 'h-8 px-3 gap-1.5 text-[12px]', loader: 'sm' },
  small: { cls: 'h-10 px-4 gap-2 text-[13px]', loader: 'sm' },
  medium: { cls: 'h-12 px-6 gap-2 text-sm', loader: 'md' },
  large: { cls: 'h-14 px-8 gap-2.5 text-[15px]', loader: 'md' },
  xlarge: { cls: 'h-16 px-10 gap-3 text-base', loader: 'lg' }
};

const SIZE_ALIAS = { sm: 'small', md: 'medium', lg: 'large' };

const sizeSpec = computed(() => SIZE_MAP[SIZE_ALIAS[props.size] || props.size] || SIZE_MAP.medium);
const sizeClasses = computed(() => sizeSpec.value.cls);

const VARIANT_MAP = {
  primary: 'filled',
  secondary: 'tonal',
  outline: 'outlined',
  ghost: 'text',
  danger: 'danger'
};

const VARIANT_CLASSES = {
  filled: 'bg-[var(--md-sys-color-primary)] text-[var(--md-sys-color-on-primary)]',
  tonal: 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]',
  elevated: 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-primary)] shadow-[var(--md-sys-elevation-level1)] hover:shadow-[var(--md-sys-elevation-level2)]',
  outlined: 'bg-transparent text-[var(--md-sys-color-primary)] border border-[var(--md-sys-color-outline-variant)]',
  text: 'bg-transparent text-[var(--md-sys-color-primary)]',
  danger: 'bg-[var(--md-sys-color-error)] text-[var(--md-sys-color-on-error)]'
};

const variantClasses = computed(() => {
  const key = VARIANT_MAP[props.variant] || props.variant;
  return VARIANT_CLASSES[key] || VARIANT_CLASSES.filled;
});
</script>

<style scoped>
/* 真正禁用：on-surface 12% 容器 + 38% 内容 */
button:disabled:not([aria-busy="true"]) {
  background-color: color-mix(in srgb, var(--md-sys-color-on-surface) 12%, transparent);
  color: color-mix(in srgb, var(--md-sys-color-on-surface) 38%, transparent);
  border-color: transparent;
  box-shadow: none;
  cursor: not-allowed;
}

/* 加载中：保留变体配色，只禁止交互，指示器与文字保持正常对比度 */
button[aria-busy="true"] {
  cursor: progress;
}
</style>
