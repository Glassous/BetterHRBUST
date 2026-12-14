<template>
  <span
    :class="[
      'inline-flex items-center whitespace-nowrap shrink-0 font-medium rounded-[var(--md-sys-shape-corner-full)] select-none leading-none transition-colors duration-150',
      sizeClasses,
      variantClasses,
      customClass
    ]"
  >
    <span
      v-if="dot"
      :class="['w-1.5 h-1.5 rounded-full mr-1.5 shrink-0', dotClasses]"
    />
    <slot />
  </span>
</template>

<script setup>
import { computed } from 'vue';

const props = defineProps({
  variant: {
    type: String,
    default: 'default' // 'default' | 'accent' | 'success' | 'warning' | 'danger' | 'info' | 'outline'
  },
  size: {
    type: String,
    default: 'md' // 'sm' | 'md'
  },
  dot: {
    type: Boolean,
    default: false
  },
  customClass: {
    type: String,
    default: ''
  }
});

const sizeClasses = computed(() => {
  return props.size === 'sm' ? 'px-2.5 py-1 text-[11px] h-5' : 'px-3 py-1.5 text-[12px] h-6';
});

const variantClasses = computed(() => {
  switch (props.variant) {
    case 'accent':
    case 'info':
      return 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]';
    case 'success':
      return 'bg-[var(--app-color-success-container)] text-[var(--app-color-success)]';
    case 'warning':
      return 'bg-[var(--app-color-warning-container)] text-[var(--app-color-warning)]';
    case 'danger':
      return 'bg-[var(--app-color-danger-container)] text-[var(--app-color-danger)]';
    case 'outline':
      return 'bg-transparent text-[var(--md-sys-color-on-surface-variant)] border border-[var(--md-sys-color-outline-variant)]';
    default:
      return 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]';
  }
});

const dotClasses = computed(() => {
  switch (props.variant) {
    case 'accent':
    case 'info':
      return 'bg-[var(--md-sys-color-primary)]';
    case 'success':
      return 'bg-[var(--app-color-success)]';
    case 'warning':
      return 'bg-[var(--app-color-warning)]';
    case 'danger':
      return 'bg-[var(--app-color-danger)]';
    default:
      return 'bg-[var(--app-color-on-surface-muted)]';
  }
});
</script>
