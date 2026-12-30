<template>
  <dl class="space-y-2.5 border-l-2 border-[var(--md-sys-color-outline-variant)] pl-3 text-[13px] leading-5">
    <div>
      <dt class="text-xs font-medium text-[var(--md-sys-color-on-surface-variant)]">{{ t('courseInfo.assessmentMethod') }}</dt>
      <dd class="mt-0.5 whitespace-pre-line break-words text-[var(--md-sys-color-on-surface)]">{{ assessment || t('studyBrief.notProvided') }}</dd>
    </div>
    <div>
      <dt class="text-xs font-medium" :class="scheduled ? 'text-[var(--md-sys-color-primary)]' : 'text-[var(--md-sys-color-on-surface-variant)]'">
        {{ upcoming?.status === 'ongoing' ? t('studyBrief.examOngoing') : t('studyBrief.nextExam') }}
      </dt>
      <dd v-if="scheduled" class="mt-0.5 break-words text-[var(--md-sys-color-on-surface)]">
        <span class="font-medium num-tabular">{{ upcoming.exam.time }}</span>
        <span v-if="upcoming.dateOnly" class="text-[var(--md-sys-color-on-surface-variant)]"> · {{ t('exam.clockTbd') }}</span>
        <span class="block text-[var(--md-sys-color-on-surface-variant)]">{{ upcoming.roomConflict ? t('studyBrief.roomConflict') : upcoming.exam.location || t('exam.roomTbd') }}</span>
      </dd>
      <dd v-else class="mt-0.5 break-words text-[var(--md-sys-color-on-surface-variant)]">
        {{ upcoming?.status === 'undated' ? t('studyBrief.examUndated') : upcoming?.status === 'ambiguous' ? t('studyBrief.examAmbiguous') : t('studyBrief.noUpcomingExam') }}
      </dd>
      <dd v-if="upcoming?.status === 'ambiguous' || upcoming?.roomConflict">
        <button type="button" class="inline-flex min-h-11 items-center gap-1 font-medium text-[var(--md-sys-color-primary)] hover:underline" @click="navigateTo('exam')">
          {{ t('studyBrief.checkExamSchedule') }} <span aria-hidden="true">→</span>
        </button>
      </dd>
    </div>
  </dl>
</template>

<script setup>
import { computed } from 'vue';
import { useSession } from '@/composables/useSession.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
const { navigateTo } = useSession();
const props = defineProps({ assessment: String, upcoming: Object });
const scheduled = computed(() => ['next', 'ongoing'].includes(props.upcoming?.status));
</script>
