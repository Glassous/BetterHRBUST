<template>
  <svg
    :viewBox="'0 0 100 100'"
    fill="currentColor"
    aria-hidden="true"
    :class="customClass"
  >
    <path :d="pathData" />
  </svg>
</template>

<script setup>
import { computed } from 'vue';

/**
 * Material 3 Expressive 有机几何形状（对齐 Android Shapes.kt / MaterialShapes）：
 * - cookie: 9 瓣曲奇（Cookie9Sided）
 * - soft-burst: 10 角柔和星芒（SoftBurst）
 * - clover: 四叶草（Clover4Leaf）
 * - arch: 拱形（Arch）
 */
const props = defineProps({
  name: {
    type: String,
    default: 'cookie' // 'cookie' | 'soft-burst' | 'clover' | 'arch'
  },
  customClass: {
    type: String,
    default: 'w-full h-full'
  }
});

function buildPolarPath(lobes, baseR, amp, phase = 0, steps = 90) {
  const pts = [];
  for (let i = 0; i < steps; i++) {
    const theta = (i / steps) * Math.PI * 2;
    const r = baseR + amp * Math.cos(lobes * theta + phase);
    pts.push([50 + r * Math.cos(theta), 50 + r * Math.sin(theta)]);
  }
  const mid = (a, b) => [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];
  const firstMid = mid(pts[pts.length - 1], pts[0]);
  let d = `M ${firstMid[0].toFixed(2)} ${firstMid[1].toFixed(2)}`;
  for (let i = 0; i < pts.length; i++) {
    const curr = pts[i];
    const next = pts[(i + 1) % pts.length];
    const m = mid(curr, next);
    d += ` Q ${curr[0].toFixed(2)} ${curr[1].toFixed(2)} ${m[0].toFixed(2)} ${m[1].toFixed(2)}`;
  }
  return `${d} Z`;
}

const SHAPE_PATHS = {
  cookie: buildPolarPath(9, 44.5, 4.8, -Math.PI / 2, 90),
  'soft-burst': buildPolarPath(10, 41.5, 8.2, 0, 100),
  clover: buildPolarPath(4, 39.5, 9.6, Math.PI / 4, 80),
  arch: 'M 10,50 A 40,40 0 0 1 90,50 L 90,82 Q 90,94 78,94 L 22,94 Q 10,94 10,82 Z'
};

const pathData = computed(() => SHAPE_PATHS[props.name] || SHAPE_PATHS.cookie);
</script>
