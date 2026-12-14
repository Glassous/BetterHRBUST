<template>
  <div
    :class="[
      'rounded-[var(--md-sys-shape-corner-medium)] transition-[background-color,box-shadow,transform] duration-200 overflow-hidden',
      variantClasses,
      hoverable ? 'hover:shadow-[var(--md-sys-elevation-level2)]' : '',
      customClass
    ]"
  >
    <div
      v-if="$slots.header || title || $slots['header-action']"
      :class="[
        'px-4 pt-4 pb-3 flex items-center justify-between gap-3',
        divider ? 'border-b border-[var(--app-color-outline-hairline)]' : ''
      ]"
    >
      <slot name="header">
        <div class="flex items-center gap-2.5 min-w-0">
          <slot name="title-prefix" />
          <div v-if="title" class="min-w-0">
            <h3 class="m3-card-title truncate">{{ title }}</h3>
            <p v-if="subtitle" class="m3-card-subtitle truncate">{{ subtitle }}</p>
          </div>
        </div>
        <div class="shrink-0 flex items-center gap-2">
          <slot name="header-action" />
        </div>
      </slot>
    </div>
    <div :class="['p-4', bodyClass]">
      <slot />
    </div>
    <div
      v-if="$slots.footer"
      class="px-4 py-3 border-t border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container)]/45"
    >
      <slot name="footer" />
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue';

/**
 * M3 Card
 *
 * filled   → surface-container（浅色纯白 / 深色 surface-container，与文本字段形成层级）
 * elevated → surface-container-low + level1，hover 升到 level2
 * outlined → surface + outline-variant 1px 描边
 * hero / plain 为应用扩展（高强调容器 / 无容器）
 * 规范圆角 12px。
 */
const props = defineProps({
  title: {
    type: String,
    default: ''
  },
  subtitle: {
    type: String,
    default: ''
  },
  hoverable: {
    type: Boolean,
    default: false
  },
  variant: {
    type: String,
    default: 'filled' // 'filled' | 'elevated' | 'outlined' | 'hero' | 'plain'
  },
  divider: {
    type: Boolean,
    default: true
  },
  customClass: {
    type: String,
    default: ''
  },
  bodyClass: {
    type: String,
    default: ''
  }
});

const variantClasses = computed(() => {
  switch (props.variant) {
    case 'outlined':
      return 'bg-[var(--md-sys-color-surface)] border border-[var(--md-sys-color-outline-variant)]';
    case 'elevated':
      return 'bg-[var(--md-sys-color-surface-container-low)] shadow-[var(--md-sys-elevation-level1)]';
    case 'hero':
      return 'rounded-[var(--md-sys-shape-corner-extra-large-increased)] bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]';
    case 'plain':
      return '';
    default:
      return 'bg-[var(--md-sys-color-surface-container)]';
  }
});
</script>

<style scoped>
.m3-card-title {
  font-size: var(--md-sys-typescale-title-medium-size);
  line-height: var(--md-sys-typescale-title-medium-line-height);
  font-weight: var(--md-sys-typescale-title-medium-weight);
  letter-spacing: var(--md-sys-typescale-title-medium-tracking);
  color: var(--md-sys-color-on-surface);
}

.m3-card-subtitle {
  margin-top: 2px;
  font-size: var(--md-sys-typescale-body-small-size);
  line-height: var(--md-sys-typescale-body-small-line-height);
  letter-spacing: var(--md-sys-typescale-body-small-tracking);
  color: var(--md-sys-color-on-surface-variant);
}
</style>
