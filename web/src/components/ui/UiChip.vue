<template>
  <component
    :is="clickable ? 'button' : 'span'"
    :type="clickable ? 'button' : undefined"
    :disabled="clickable && disabled ? true : undefined"
    :aria-pressed="variant === 'filter' ? selected : undefined"
    :class="[
      'md-state-layer inline-flex items-center gap-2 shrink-0 select-none whitespace-nowrap',
      'h-8 pl-3 pr-4 text-[13px] font-medium',
      'rounded-[var(--md-sys-shape-corner-small)]',
      'transition-[background-color,color,border-color,box-shadow] duration-150',
      clickable ? 'cursor-pointer' : '',
      variantClasses,
      customClass
    ]"
    @click="clickable && !disabled ? $emit('click', $event) : undefined"
  >
    <span v-if="$slots.icon || (variant === 'filter' && selected)" class="inline-flex shrink-0">
      <slot name="icon">
        <svg viewBox="0 0 24 24" class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M4 12.5 9 17.5 20 6.5" />
        </svg>
      </slot>
    </span>
    <slot />
    <span v-if="$slots.trailing" class="inline-flex shrink-0 -mr-1.5">
      <slot name="trailing" />
    </span>
  </component>
</template>

<script setup>
import { computed } from 'vue';

/**
 * M3 Chip
 *
 * variant：assist（描边）/ filter（可选中）/ input（可删除）/ suggestion（悬浮）
 * 规范高度 32px、圆角 8px，选中态走 secondary-container。
 */
const props = defineProps({
  variant: {
    type: String,
    default: 'assist' // 'assist' | 'filter' | 'input' | 'suggestion'
  },
  selected: {
    type: Boolean,
    default: false
  },
  elevated: {
    type: Boolean,
    default: false
  },
  disabled: {
    type: Boolean,
    default: false
  },
  clickable: {
    type: Boolean,
    default: true
  },
  customClass: {
    type: String,
    default: ''
  }
});

defineEmits(['click']);

const variantClasses = computed(() => {
  if (props.variant === 'filter' && props.selected) {
    return 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] border border-transparent';
  }
  if (props.variant === 'suggestion' || props.elevated) {
    return 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface-variant)] border border-transparent shadow-[var(--md-sys-elevation-level1)]';
  }
  return 'bg-transparent text-[var(--md-sys-color-on-surface-variant)] border border-[var(--md-sys-color-outline-variant)]';
});
</script>
