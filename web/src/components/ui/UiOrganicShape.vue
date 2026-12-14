<template>
  <svg
    viewBox="0 0 100 100"
    fill="currentColor"
    aria-hidden="true"
    :class="customClass"
  >
    <path :d="pathData" />
  </svg>
</template>

<script setup>
import { computed } from 'vue';
import { morphPath, shapePath } from '@/utils/materialShapes.js';

/**
 * Material 3 Expressive 形状（MaterialShapes）
 *
 * 名称沿用旧值以保持向后兼容：
 *   cookie  → cookie-9-sided
 *   clover  → clover
 *   arch    → arch（显式路径）
 * 其余直接使用 materialShapes.js 里的规范名称。
 * 传 morphTo + morphProgress 可在两个形状之间插值。
 */
const props = defineProps({
  name: {
    type: String,
    default: 'cookie-9-sided'
  },
  morphTo: {
    type: String,
    default: ''
  },
  morphProgress: {
    type: Number,
    default: 0
  },
  customClass: {
    type: String,
    default: 'w-full h-full'
  }
});

const ALIASES = {
  cookie: 'cookie-9-sided',
  'cookie4': 'cookie-4-sided',
  'cookie6': 'cookie-6-sided',
  'cookie7': 'cookie-7-sided',
  'cookie9': 'cookie-9-sided',
  'cookie12': 'cookie-12-sided'
};

const resolved = computed(() => ALIASES[props.name] || props.name);

const pathData = computed(() => (
  props.morphTo
    ? morphPath(resolved.value, props.morphTo, props.morphProgress)
    : shapePath(resolved.value)
));
</script>
