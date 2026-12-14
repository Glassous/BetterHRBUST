<template>
  <span
    aria-hidden="true"
    :class="['m3-shimmer block shrink-0', circle ? 'rounded-[var(--md-sys-shape-corner-full)]' : '', customClass]"
    :style="skeletonStyle"
  />
</template>

<script setup>
import { computed } from 'vue';

/**
 * M3E 骨架屏
 *
 * 统一此前 4 处各自实现的加载占位（shimmer + animate-pulse），
 * 用 surface-container-high → highest 的微光扫过，1.4s 循环。
 */
const props = defineProps({
  width: {
    type: String,
    default: '100%'
  },
  height: {
    type: String,
    default: '1rem'
  },
  radius: {
    type: String,
    default: 'var(--md-sys-shape-corner-small)'
  },
  circle: {
    type: Boolean,
    default: false
  },
  customClass: {
    type: String,
    default: ''
  }
});

const skeletonStyle = computed(() => ({
  width: props.width,
  height: props.height,
  borderRadius: props.circle ? undefined : props.radius
}));
</script>
