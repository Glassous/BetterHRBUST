<template>
  <div
    class="m3-refresh-indicator"
    :style="wrapperStyle"
    aria-hidden="true"
  >
    <div class="m3-refresh-indicator__container">
      <UiLoadingIndicator
        v-if="state === 'refreshing'"
        size="sm"
        :label="t('common.refreshing')"
      />
      <svg
        v-else
        viewBox="0 0 24 24"
        class="w-4 h-4"
        fill="none"
        stroke="currentColor"
        stroke-width="2.4"
        stroke-linecap="round"
      >
        <circle
          cx="12"
          cy="12"
          r="9"
          class="opacity-25"
        />
        <circle
          cx="12"
          cy="12"
          r="9"
          :stroke-dasharray="circumference"
          :stroke-dashoffset="dashOffset"
          class="m3-refresh-indicator__arc"
        />
      </svg>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue';
import UiLoadingIndicator from './UiLoadingIndicator.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

/**
 * M3E 下拉刷新指示器
 *
 * 圆形 surface-container-high 容器 + level1 阴影，
 * 下拉阶段用圆环弧度表示距离阈值，刷新阶段换成 7 形状变形加载指示器。
 */
const props = defineProps({
  distance: {
    type: Number,
    default: 0
  },
  state: {
    type: String,
    default: 'idle' // 'idle' | 'pulling' | 'armed' | 'refreshing' | 'settling'
  },
  threshold: {
    type: Number,
    default: 80
  }
});

const SIZE = 40;
const GAP = 8;

const circumference = 2 * Math.PI * 9;

const ratio = computed(() => Math.min(1, Math.max(0, props.distance / props.threshold)));
const dashOffset = computed(() => circumference * (1 - ratio.value));

const visible = computed(() => props.state === 'refreshing' || props.distance > 4);

const wrapperStyle = computed(() => ({
  transform: `translateY(${Math.max(0, props.distance) - SIZE - GAP}px) scale(${props.state === 'refreshing' ? 1 : 0.8 + ratio.value * 0.2})`,
  opacity: visible.value ? 1 : 0,
  transition: props.state === 'pulling' || props.state === 'armed' ? 'none' : 'transform 320ms var(--md-sys-motion-spring-spatial-default), opacity 200ms linear'
}));
</script>

<style scoped>
.m3-refresh-indicator {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  pointer-events: none;
  will-change: transform, opacity;
}

.m3-refresh-indicator__container {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: var(--md-sys-shape-corner-full);
  background-color: var(--md-sys-color-surface-container-high);
  color: var(--md-sys-color-primary);
  box-shadow: var(--md-sys-elevation-level1);
}

.m3-refresh-indicator__arc {
  transition: stroke-dashoffset 120ms linear;
}
</style>
