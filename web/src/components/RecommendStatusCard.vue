<template>
  <section :aria-label="t('recommend.title')" class="p-5 space-y-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <span class="text-sm font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('recommend.title') }}</span>
      <UiBadge size="sm" :variant="badgeTone">{{ badgeLabel }}</UiBadge>
    </div>

    <p class="text-[12px] text-[var(--md-sys-color-on-surface-variant)] leading-snug">
      {{ result.policy ? result.policy.title : t('recommend.noPolicy') }}
    </p>

    <div>
      <div class="text-[28px] leading-tight font-bold num-tabular" :class="result.policy && !result.retakeWithinLimit ? 'text-[var(--app-color-danger)]' : 'text-[var(--md-sys-color-on-surface)]'">
        {{ result.courseCount || result.retakeCount ? result.retakeCount : '—' }}
        <span v-if="result.policy" class="text-sm font-normal text-[var(--app-color-on-surface-muted)]">/ {{ result.retakeLimit }}</span>
      </div>
      <div class="text-[13px] mt-1 text-[var(--md-sys-color-on-surface-variant)]">
        {{ result.policy ? t('recommend.retakeLabelWithPolicy') : t('recommend.retakeLabelLocal') }}
      </div>
      <p v-if="result.policy && !result.retakeWithinLimit" class="mt-1 text-[13px] text-[var(--app-color-danger)]">{{ t('recommend.overLimit', { n: result.retakeCount - result.retakeLimit }) }}</p>
    </div>

    <div class="space-y-1.5 text-[13px]">
      <div class="flex flex-wrap items-baseline justify-between gap-1.5">
        <span class="text-[var(--md-sys-color-on-surface-variant)]">{{ result.policy ? t('recommend.nonElectiveExams') : t('recommend.requiredScores') }}</span>
        <strong :class="passTone">{{ result.failedCount ? t('recommend.failedCount', { n: result.failedCount }) : result.confirmedCount ? t('recommend.allConfirmedPassed') : t('recommend.noConfirmedScores') }}</strong>
      </div>
      <div v-if="result.pendingCount" class="flex items-baseline justify-between gap-1.5 text-[var(--md-sys-color-on-surface-variant)]">
        <span>{{ t('score.statusPending') }}</span><strong class="num-tabular">{{ t('program.coursesCount', { n: result.pendingCount }) }}</strong>
      </div>
      <div v-if="result.unknownCount" class="flex items-baseline justify-between gap-1.5 text-[var(--md-sys-color-on-surface-variant)]">
        <span>{{ t('recommend.unknownCourseInfo') }}</span><strong class="num-tabular">{{ t('program.coursesCount', { n: result.unknownCount }) }}</strong>
      </div>
    </div>

    <div class="pt-2 border-t border-[var(--md-sys-color-outline-variant)] text-[12px] leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">
      <template v-if="result.policy">
        <p>{{ t('recommend.policyScopeNote') }}</p>
        <a :href="result.policy.reference" target="_blank" rel="noopener noreferrer" class="inline-block mt-1 font-semibold text-[var(--md-sys-color-primary)] underline underline-offset-2">
          {{ t('recommend.viewPolicy', { date: result.policy.date }) }}
        </a>
      </template>
      <p v-else>{{ t('recommend.localFallbackNote') }}</p>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({ result: { type: Object, required: true } });
const badgeLabel = computed(() => ({
  'met': t('recommend.statusMet'),
  'unmet': t('recommend.statusUnmet'),
  'pending': t('recommend.statusPending'),
  'rule-unknown': t('recommend.statusRuleUnknown')
}[props.result.status]));
const badgeTone = computed(() => props.result.status === 'met' ? 'success' :
  props.result.status === 'unmet' ? 'danger' : 'outline');
const passTone = computed(() => props.result.failedCount ? 'text-[var(--app-color-danger)]' :
  props.result.confirmedCount && !props.result.pendingCount && !props.result.unknownCount ?
    'text-[var(--app-color-success)]' : 'text-[var(--md-sys-color-on-surface)]');
</script>
