<template>
  <div
    class="relative w-full h-3 flex items-center"
    role="progressbar"
    :aria-valuenow="Math.round(clamped * 100)"
    aria-valuemin="0"
    aria-valuemax="100"
    :aria-label="label || undefined"
  >
    <svg
      class="w-full h-full overflow-visible"
      viewBox="0 0 200 12"
      preserveAspectRatio="none"
      aria-hidden="true"
    >
      <!-- 未完成轨道 -->
      <line
        x1="2"
        y1="6"
        x2="198"
        y2="6"
        :stroke="trackColor"
        stroke-width="3.2"
        stroke-linecap="round"
      />
      <!-- 已完成 M3E 正弦波浪轨道 -->
      <clipPath :id="clipId">
        <rect x="0" y="0" :width="Math.max(0, clamped * 200)" height="12" />
      </clipPath>
      <path
        v-if="clamped > 0.005"
        :d="wavePath"
        fill="none"
        :stroke="activeColor"
        stroke-width="3.2"
        stroke-linecap="round"
        :clip-path="`url(#${clipId})`"
        class="transition-[clip-path] duration-500 ease-[var(--ease-emphasized)]"
      />
    </svg>
  </div>
</template>

<script setup>
import { computed, useId } from 'vue';

/**
 * MD3E 波浪线性进度条（对标 Android LinearWavyProgressIndicator）
 */
const props = defineProps({
  progress: {
    type: Number,
    default: 0
  },
  tone: {
    type: String,
    default: 'primary' // 'primary' | 'secondary' | 'tertiary' | 'error'
  },
  label: {
    type: String,
    default: ''
  }
});

const clipId = `wavy-${useId()}`;

const clamped = computed(() => {
  const n = Number(props.progress);
  if (!Number.isFinite(n)) return 0;
  return Math.max(0, Math.min(1, n));
});

const activeColor = computed(() => {
  switch (props.tone) {
    case 'secondary': return 'var(--md-secondary)';
    case 'tertiary': return 'var(--md-tertiary)';
    case 'error': return 'var(--md-error)';
    default: return 'var(--md-primary)';
  }
});

const trackColor = computed(() => {
  switch (props.tone) {
    case 'secondary': return 'color-mix(in srgb, var(--md-secondary) 20%, transparent)';
    case 'tertiary': return 'color-mix(in srgb, var(--md-tertiary) 20%, transparent)';
    case 'error': return 'color-mix(in srgb, var(--md-error) 20%, transparent)';
    default: return 'color-mix(in srgb, var(--md-primary) 20%, transparent)';
  }
});

// 生成平滑正弦波路径（周期 20px，振幅 2.6px）
const wavePath = (() => {
  const pts = [];
  for (let x = 2; x <= 198; x += 2) {
    const y = 6 + Math.sin((x / 20) * Math.PI * 2) * 2.4;
    pts.push(`${x === 2 ? 'M' : 'L'} ${x} ${y.toFixed(2)}`);
  }
  return pts.join(' ');
})();
</script>
