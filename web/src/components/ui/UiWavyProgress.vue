<template>
  <div
    ref="containerRef"
    class="relative w-full"
    :style="{ height: `${containerHeight}px` }"
    role="progressbar"
    :aria-valuenow="indeterminate ? undefined : Math.round(clamped * 100)"
    aria-valuemin="0"
    aria-valuemax="100"
    :aria-label="label || undefined"
    :class="customClass"
  >
    <svg
      class="w-full h-full overflow-visible"
      :viewBox="`0 0 ${svgWidth} ${containerHeight}`"
      aria-hidden="true"
    >
      <defs>
        <clipPath :id="clipId">
          <rect
            v-if="indeterminate"
            class="m3-wavy-clip"
            x="0"
            y="0"
            :width="svgWidth * 0.35"
            :height="containerHeight"
          />
          <rect
            v-else
            x="0"
            y="0"
            :width="activeWidth"
            :height="containerHeight"
            :style="{ width: `${activeWidth}px` }"
            class="m3-wavy-clip-done"
          />
        </clipPath>
      </defs>

      <!-- 未完成轨道 -->
      <line
        :x1="cap"
        :y1="centerY"
        :x2="Math.max(cap, svgWidth - cap)"
        :y2="centerY"
        :stroke="trackColor"
        :stroke-width="trackThickness"
        stroke-linecap="round"
      />

      <!-- M3E 正弦波浪轨道：整条路径向左漂移，1 波长/秒 -->
      <g :clip-path="`url(#${clipId})`">
        <g class="m3-wavy-drift" :class="indeterminate ? 'm3-wavy-drift--fast' : ''">
          <path
            :d="wavePath"
            fill="none"
            :stroke="activeColor"
            :stroke-width="activeThickness"
            stroke-linecap="round"
            class="m3-wavy-wave"
            :style="{ '--m3-wave-amp': amplitudeScale }"
          />
        </g>
      </g>

      <!-- 轨道末端 stop 指示点 -->
      <circle
        v-if="!indeterminate && stopSize > 0"
        :cx="svgWidth - stopSize / 2 - 1"
        :cy="centerY"
        :r="stopSize / 2"
        :fill="activeColor"
      />
    </svg>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, useId } from 'vue';

/**
 * M3E 波浪线性进度条（LinearWavyProgressIndicator）
 *
 * 规范：轨道/活动段 4px、振幅 3px、波长 40px（不确定态 20px）、
 * stop 点 4px、轨道与活动段间隙 2px；波速 1 波长/秒。
 * 确定态在 progress ≤ 10% 或 ≥ 95% 时振幅收为 0。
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
  },
  customClass: {
    type: String,
    default: ''
  }
});

const WAVELENGTH = 40;
const INDETERMINATE_WAVELENGTH = 20;
const TRACK_THICKNESS = 4;
const ACTIVE_THICKNESS = 4;
const AMPLITUDE = 3;
const STOP_SIZE = 4;
const GAP = 2;
const containerHeight = 10;

const clipId = `wavy-${useId().replace(/[^a-zA-Z0-9_-]/g, '')}`;

const containerRef = ref(null);
const svgWidth = ref(240);

const indeterminate = computed(() => props.progress === null || props.progress === undefined || !Number.isFinite(Number(props.progress)));

const clamped = computed(() => {
  if (indeterminate.value) return 0;
  return Math.max(0, Math.min(1, Number(props.progress)));
});

const centerY = computed(() => containerHeight / 2);
const cap = computed(() => TRACK_THICKNESS / 2);
const trackThickness = TRACK_THICKNESS;
const activeThickness = ACTIVE_THICKNESS;
const stopSize = computed(() => (indeterminate.value ? 0 : STOP_SIZE));

const activeColor = computed(() => {
  switch (props.tone) {
    case 'secondary': return 'var(--md-sys-color-secondary)';
    case 'tertiary': return 'var(--md-sys-color-tertiary)';
    case 'error': return 'var(--md-sys-color-error)';
    default: return 'var(--md-sys-color-primary)';
  }
});

const trackColor = computed(() => 'var(--md-sys-color-secondary-container)');

/** 10% 以下、95% 以上振幅归零，其余满振幅 */
const amplitudeScale = computed(() => {
  if (indeterminate.value) return '1';
  return clamped.value <= 0.1 || clamped.value >= 0.95 ? '0' : '1';
});

const activeWidth = computed(() => {
  const usable = Math.max(0, svgWidth.value - (STOP_SIZE + GAP));
  return Math.max(0, clamped.value * usable);
});

// 波长按 px 生成，两端各多留一个波长用于无缝漂移
const wavePath = computed(() => {
  const wavelength = indeterminate.value ? INDETERMINATE_WAVELENGTH : WAVELENGTH;
  const from = -wavelength * 2;
  const to = svgWidth.value + wavelength * 2;
  const step = 2;
  const pts = [];
  for (let x = from; x <= to; x += step) {
    const y = centerY.value + Math.sin(((x % wavelength) / wavelength) * Math.PI * 2) * AMPLITUDE;
    pts.push(`${pts.length === 0 ? 'M' : 'L'} ${x.toFixed(2)} ${y.toFixed(2)}`);
  }
  return pts.join(' ');
});

let observer = null;

onMounted(() => {
  const el = containerRef.value;
  if (!el) return;
  const sync = () => {
    const width = Math.round(el.getBoundingClientRect().width);
    if (width > 0) svgWidth.value = width;
  };
  sync();
  if (typeof ResizeObserver === 'function') {
    observer = new ResizeObserver(sync);
    observer.observe(el);
  }
});

onBeforeUnmount(() => {
  observer?.disconnect();
  observer = null;
});
</script>

<style scoped>
.m3-wavy-drift {
  animation: m3WavyDrift 1s linear infinite;
}

.m3-wavy-drift--fast {
  animation-duration: 1s;
}

@keyframes m3WavyDrift {
  from { transform: translateX(0); }
  to { transform: translateX(-40px); }
}

.m3-wavy-wave {
  transform-box: view-box;
  transform-origin: center;
  transform: scaleY(var(--m3-wave-amp, 1));
  transition: transform var(--md-sys-motion-duration-long2) var(--md-sys-motion-easing-standard);
}

.m3-wavy-clip {
  animation: m3WavyClip 1750ms var(--md-sys-motion-easing-emphasized-accelerate) infinite;
}

@keyframes m3WavyClip {
  0% { transform: translateX(-40%); }
  100% { transform: translateX(300%); }
}

.m3-wavy-clip-done {
  transition: width var(--md-sys-motion-duration-long2) var(--md-sys-motion-easing-linear);
}

@media (prefers-reduced-motion: reduce) {
  .m3-wavy-drift,
  .m3-wavy-clip {
    animation: none;
  }
}
</style>
