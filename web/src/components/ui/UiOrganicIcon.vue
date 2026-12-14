<template>
  <div
    :class="[
      'relative inline-flex items-center justify-center shrink-0 select-none',
      sizeClasses.box,
      customClass
    ]"
  >
    <UiOrganicShape
      :name="shape"
      :class="['absolute inset-0 w-full h-full pointer-events-none', toneClasses.bg]"
    />
    <span :class="['relative z-10 inline-flex items-center justify-center', toneClasses.fg]">
      <slot>
        <Icon v-if="icon" :name="icon" :customClass="sizeClasses.icon" />
      </slot>
    </span>
  </div>
</template>

<script setup>
import { computed } from 'vue';
import UiOrganicShape from './UiOrganicShape.vue';
import Icon from '@/components/icons/Icon.vue';

const props = defineProps({
  icon: {
    type: String,
    default: ''
  },
  shape: {
    type: String,
    default: 'cookie' // 'cookie' | 'soft-burst' | 'clover' | 'arch'
  },
  tone: {
    type: String,
    default: 'primary' // 'primary' | 'secondary' | 'tertiary' | 'error' | 'surface' | 'primary-solid'
  },
  size: {
    type: String,
    default: 'md' // 'sm' | 'md' | 'lg' | 'xl'
  },
  customClass: {
    type: String,
    default: ''
  }
});

const sizeClasses = computed(() => {
  switch (props.size) {
    case 'sm': return { box: 'w-9 h-9', icon: 'w-[17px] h-[17px]' };
    case 'lg': return { box: 'w-12 h-12', icon: 'w-[22px] h-[22px]' };
    case 'xl': return { box: 'w-14 h-14', icon: 'w-6 h-6' };
    default: return { box: 'w-10 h-10', icon: 'w-[19px] h-[19px]' };
  }
});

const toneClasses = computed(() => {
  switch (props.tone) {
    case 'secondary':
      return { bg: 'text-[var(--md-sys-color-secondary-container)]', fg: 'text-[var(--md-sys-color-on-secondary-container)]' };
    case 'tertiary':
      return { bg: 'text-[var(--md-sys-color-tertiary-container)]', fg: 'text-[var(--md-sys-color-on-tertiary-container)]' };
    case 'error':
      return { bg: 'text-[var(--md-sys-color-error-container)]', fg: 'text-[var(--md-sys-color-on-error-container)]' };
    case 'surface':
      return { bg: 'text-[var(--md-sys-color-surface-container-high)]', fg: 'text-[var(--md-sys-color-primary)]' };
    case 'primary-solid':
      return { bg: 'text-[var(--md-sys-color-primary)]', fg: 'text-[var(--md-sys-color-on-primary)]' };
    default:
      return { bg: 'text-[var(--md-sys-color-primary-container)]', fg: 'text-[var(--md-sys-color-on-primary-container)]' };
  }
});
</script>
