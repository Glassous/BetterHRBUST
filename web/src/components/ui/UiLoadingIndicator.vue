<template>
  <span
    role="status"
    :aria-label="label"
    :class="['inline-flex items-center justify-center shrink-0', sizeClass, customClass]"
  >
    <UiOrganicShape
      name="cookie"
      class="w-full h-full text-current m3e-loader-spin"
    />
  </span>
</template>

<script setup>
import { computed } from 'vue';
import UiOrganicShape from './UiOrganicShape.vue';

/**
 * MD3E 多边形形变加载指示器（对标 Android LoadingIndicator）
 */
const props = defineProps({
  size: {
    type: String,
    default: 'md' // 'sm' | 'md' | 'lg'
  },
  label: {
    type: String,
    default: '加载中'
  },
  customClass: {
    type: String,
    default: ''
  }
});

const sizeClass = computed(() => {
  switch (props.size) {
    case 'sm': return 'w-4 h-4';
    case 'lg': return 'w-10 h-10';
    default: return 'w-5 h-5';
  }
});
</script>

<style scoped>
@keyframes m3eLoaderPulseSpin {
  0% {
    transform: rotate(0deg) scale(0.92);
  }
  50% {
    transform: rotate(180deg) scale(1.06);
  }
  100% {
    transform: rotate(360deg) scale(0.92);
  }
}

.m3e-loader-spin {
  animation: m3eLoaderPulseSpin 1.35s var(--ease-emphasized) infinite;
}

@media (prefers-reduced-motion: reduce) {
  .m3e-loader-spin {
    animation: none;
  }
}
</style>
