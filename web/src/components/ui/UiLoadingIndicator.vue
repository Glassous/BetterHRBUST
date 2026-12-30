<template>
  <span
    role="status"
    :aria-label="label || t('common.loading')"
    :class="['inline-flex items-center justify-center shrink-0', sizeClass, customClass]"
  >
    <span :class="['inline-flex w-full h-full', indeterminate ? 'm3-loader-spin' : '']">
      <svg
        viewBox="0 0 100 100"
        class="w-full h-full"
        :style="{ transform: `rotate(${rotationValue}deg)` }"
        aria-hidden="true"
      >
        <path :d="pathData" fill="currentColor" />
      </svg>
    </span>
  </span>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { morphPath } from '@/utils/materialShapes.js';
import { prefersReducedMotion, springValue } from '@/utils/motion.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

/**
 * M3E 加载指示器
 *
 * 不确定态：soft-burst → cookie9 → pentagon → pill → sunny → cookie4 → oval
 *   每 650ms 变形一次，spring(0.6, 200)，每次额外 +90°，
 *   全局旋转 360° / 4666ms。
 * 确定态：circle(旋转 18°) → soft-burst，绘制旋转 -180° × progress。
 */
const props = defineProps({
  size: {
    type: String,
    default: 'md' // 'sm' | 'md' | 'lg'
  },
  label: {
    type: String,
    default: ''
  },
  // 传值进入确定态
  progress: {
    type: Number,
    default: null
  },
  customClass: {
    type: String,
    default: ''
  }
});

const SEQUENCE = [
  'soft-burst',
  'cookie-9-sided',
  'pentagon',
  'pill',
  'sunny',
  'cookie-4-sided',
  'oval'
];

const DETERMINATE = ['circle', 'soft-burst'];

const MORPH_DELAY = 650;
const DAMPING = 0.6;
const STIFFNESS = 200;
const VISIBILITY_THRESHOLD = 0.1;

const indeterminate = computed(() => props.progress === null || props.progress === undefined || !Number.isFinite(Number(props.progress)));
const clampedProgress = computed(() => (indeterminate.value ? 0 : Math.max(0, Math.min(1, Number(props.progress)))));

const sizeClass = computed(() => {
  switch (props.size) {
    case 'sm': return 'w-4 h-4';
    case 'lg': return 'w-6 h-6';
    case 'xl': return 'w-10 h-10';
    default: return 'w-5 h-5';
  }
});

const index = ref(0);
const morphT = ref(0);
const rotation = ref(0);

const pathData = computed(() => {
  if (!indeterminate.value) {
    return morphPath(DETERMINATE[0], DETERMINATE[1], clampedProgress.value);
  }
  return morphPath(SEQUENCE[index.value % SEQUENCE.length], SEQUENCE[(index.value + 1) % SEQUENCE.length], morphT.value);
});

const rotationValue = computed(() => (
  indeterminate.value ? rotation.value : -180 * clampedProgress.value
));

let rafId = 0;
let delayId = 0;
let startTs = 0;
let duration = 300;

function morphDuration() {
  // 与 Compose 一致：spring 收敛到 visibilityThreshold(0.1) 的时长
  const w0 = Math.sqrt(STIFFNESS);
  return (-Math.log(VISIBILITY_THRESHOLD) / (DAMPING * w0)) * 1000;
}

function step(ts) {
  if (!startTs) startTs = ts;
  const elapsed = ts - startTs;
  const t = Math.min(1, elapsed / duration);
  const value = springValue((t * duration) / 1000, DAMPING, STIFFNESS);
  morphT.value = Math.max(0, Math.min(1, value));

  if (t < 1) {
    rafId = requestAnimationFrame(step);
    return;
  }

  index.value = (index.value + 1) % SEQUENCE.length;
  morphT.value = 0;
  rotation.value = (rotation.value + 90) % 360;
  startTs = 0;
  delayId = window.setTimeout(loop, MORPH_DELAY);
}

function loop() {
  if (!indeterminate.value || prefersReducedMotion()) return;
  duration = morphDuration();
  rafId = requestAnimationFrame(step);
}

function stop() {
  cancelAnimationFrame(rafId);
  clearTimeout(delayId);
  rafId = 0;
  delayId = 0;
  startTs = 0;
}

watch(indeterminate, value => {
  stop();
  if (value) {
    index.value = 0;
    morphT.value = 0;
    rotation.value = 0;
    loop();
  }
});

onMounted(() => {
  if (indeterminate.value) loop();
});

onBeforeUnmount(stop);
</script>
