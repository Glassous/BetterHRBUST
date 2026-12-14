<template>
  <component
    :is="tag"
    v-ripple="interactive"
    :type="tag === 'button' ? 'button' : undefined"
    :class="[
      'relative overflow-hidden text-left transition-[background-color,box-shadow,transform] duration-200',
      shapeClass,
      toneClass,
      paddingClass,
      interactive ? 'md-state-layer cursor-pointer hover:shadow-[var(--md-sys-elevation-level2)]' : '',
      customClass
    ]"
    :style="cardStyle"
    @click="interactive ? $emit('click', $event) : undefined"
  >
    <!-- MD3E 角落有机几何底纹（半裁切，打破矩形卡片呆板感） -->
    <div
      v-if="decorShape"
      aria-hidden="true"
      :class="['pointer-events-none absolute select-none', decorPosClass, decorColorClass]"
      :style="decorSizeStyle"
    >
      <UiOrganicShape :name="decorShape" />
    </div>

    <div class="relative z-10 h-full">
      <slot />
    </div>
  </component>
</template>

<script setup>
import { computed } from 'vue';
import UiOrganicShape from './UiOrganicShape.vue';

/**
 * MD3E 色彩表面分层卡片（对标 Android TonalSurfaceCard & BentoAccentCard）：
 * 无生硬 1px 边框、无液态玻璃模糊，通过色阶容器 + 有机角落底纹建立层次。
 */
const props = defineProps({
  tag: {
    type: String,
    default: 'div'
  },
  tone: {
    type: String,
    default: 'surface' // 'surface' | 'surface-low' | 'primary' | 'secondary' | 'tertiary' | 'error' | 'course'
  },
  shape: {
    type: String,
    default: 'bento' // 'bento' (24px) | 'card' (28px) | 'hero' (32px)
  },
  padding: {
    type: String,
    default: 'md' // 'none' | 'sm' | 'md' | 'lg'
  },
  interactive: {
    type: Boolean,
    default: false
  },
  decorShape: {
    type: String,
    default: '' // '' | 'cookie' | 'soft-burst' | 'clover' | 'arch'
  },
  decorPosition: {
    type: String,
    default: 'top-right' // 'top-right' | 'bottom-right'
  },
  decorSize: {
    type: Number,
    default: 104
  },
  cardStyle: {
    type: Object,
    default: null
  },
  customClass: {
    type: String,
    default: ''
  }
});

defineEmits(['click']);

const shapeClass = computed(() => {
  switch (props.shape) {
    case 'hero': return 'rounded-[var(--md-sys-shape-corner-extra-large-increased)]';
    case 'card': return 'rounded-[var(--md-sys-shape-corner-extra-large)]';
    default: return 'rounded-[var(--app-shape-bento)]';
  }
});

const paddingClass = computed(() => {
  switch (props.padding) {
    case 'none': return '';
    case 'sm': return 'p-3.5 sm:p-4';
    case 'lg': return 'p-5 sm:p-6';
    default: return 'p-4.5 sm:p-5';
  }
});

const toneClass = computed(() => {
  switch (props.tone) {
    case 'surface-low':
      return 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface)]';
    case 'primary':
      return 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]';
    case 'secondary':
      return 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]';
    case 'tertiary':
      return 'bg-[var(--md-sys-color-tertiary-container)] text-[var(--md-sys-color-on-tertiary-container)]';
    case 'error':
      return 'bg-[var(--md-sys-color-error-container)] text-[var(--md-sys-color-on-error-container)]';
    case 'course':
      return 'course-card';
    default:
      return 'bg-[var(--md-sys-color-surface-container)] text-[var(--md-sys-color-on-surface)]';
  }
});

const decorPosClass = computed(() => {
  if (props.decorPosition === 'bottom-right') {
    return '-right-6 -bottom-6';
  }
  return '-right-6 -top-5';
});

const decorColorClass = computed(() => {
  switch (props.tone) {
    case 'primary':
      return 'text-[var(--md-sys-color-primary)] opacity-[0.12]';
    case 'secondary':
      return 'text-[var(--md-sys-color-secondary)] opacity-[0.13]';
    case 'tertiary':
      return 'text-[var(--md-sys-color-tertiary)] opacity-[0.13]';
    case 'error':
      return 'text-[var(--md-sys-color-error)] opacity-[0.12]';
    case 'course':
      return 'text-current opacity-[0.11]';
    default:
      return 'text-[var(--md-sys-color-primary)] opacity-[0.06]';
  }
});

const decorSizeStyle = computed(() => ({
  width: `${props.decorSize}px`,
  height: `${props.decorSize}px`
}));
</script>
