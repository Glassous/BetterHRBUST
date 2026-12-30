<template>
  <ul class="space-y-0.5">
    <li
      v-for="(segment, index) in segments"
      :key="`${segment.key}-${segment.startWeek}-${index}`"
      :class="[
        'flex items-stretch gap-3 rounded-[var(--md-sys-shape-corner-large)] px-3 py-2 transition-colors',
        statusOf(segment) === 'current' ? 'bg-[var(--app-color-primary-soft)]/70 ring-1 ring-inset ring-[var(--app-color-primary-border)]' : '',
        statusOf(segment) === 'past' ? 'opacity-55' : ''
      ]"
    >
      <span class="w-1 shrink-0 rounded-full" :style="barStyle(segment)"></span>

      <div class="min-w-0 flex-1">
        <div class="flex flex-wrap items-center gap-x-2 gap-y-1">
          <span
            :class="['text-[13px] text-[var(--md-sys-color-on-surface)]', statusOf(segment) === 'current' ? 'font-semibold' : 'font-medium']"
            :title="segment.label"
          >
            {{ segment.short }}
          </span>
          <span v-if="statusOf(segment) === 'current'" class="text-[11px] font-semibold text-[var(--md-sys-color-primary)]">{{ t('timetable.slotOngoing') }}</span>
          <span v-else-if="statusOf(segment) === 'past'" class="text-[11px] text-[var(--app-color-on-surface-muted)]">{{ t('exam.finished') }}</span>
          <span v-else-if="currentWeek" class="text-[11px] text-[var(--app-color-on-surface-muted)]">
            {{ t('processStage.startsInWeeks', { n: segment.startWeek - currentWeek }) }}
          </span>
        </div>

        <div class="mt-0.5 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">
          <span>{{ formatWeekRange(segment) }}</span>
          <span v-if="dateRange(segment)">{{ dateRange(segment) }}</span>
          <span>{{ weekText(segment) }}</span>
          <span v-if="segment.note">{{ segment.note }}</span>
        </div>
      </div>
    </li>
  </ul>
</template>

<script setup>
import { formatWeekRange, stageStatusOf } from '@/utils/teachingProcess.js';
import { stageDotStyle } from '@/utils/teachingProcessSymbols.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({
  segments: { type: Array, default: () => [] },
  weeks: { type: Array, default: () => [] },
  currentWeek: { type: Number, default: 0 }
});

function statusOf(segment) {
  return stageStatusOf(segment, props.currentWeek);
}

function barStyle(segment) {
  const style = stageDotStyle(segment.group, segment.key);
  return style.backgroundColor ? { backgroundColor: style.backgroundColor } : { backgroundColor: 'var(--md-sys-color-outline-variant)' };
}

function weekText(segment) {
  const count = segment.weekCount;
  if (!count) return '';
  if (count < 1) return t('processStage.halfWeek');
  const whole = Math.floor(count);
  return Number.isInteger(count) ? t('process.weeksUnit', { n: whole }) : t('processStage.weeksAndHalf', { n: whole });
}

function dateRange(segment) {
  const start = props.weeks[segment.startWeek - 1];
  const end = props.weeks[segment.endWeek - 1];
  if (!start || !end) return '';
  const format = iso => {
    const [, month, day] = iso.split('-');
    return `${Number(month)}/${day}`;
  };
  return `${format(start.mon)} – ${format(end.sun)}`;
}
</script>
