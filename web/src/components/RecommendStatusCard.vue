<template>
  <section aria-label="推免成绩条件自检" class="p-5 space-y-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <span class="text-sm font-semibold text-[var(--md-sys-color-on-surface)]">推免成绩条件自检</span>
      <UiBadge size="sm" :variant="badgeTone">{{ badgeLabel }}</UiBadge>
    </div>

    <p class="text-[12px] text-[var(--md-sys-color-on-surface-variant)] leading-snug">
      {{ result.policy ? result.policy.title : '未匹配到当前学院细则 · 显示必修记录' }}
    </p>

    <div>
      <div class="text-[28px] leading-tight font-bold num-tabular" :class="result.policy && !result.retakeWithinLimit ? 'text-[var(--app-color-danger)]' : 'text-[var(--md-sys-color-on-surface)]'">
        {{ result.courseCount || result.retakeCount ? result.retakeCount : '—' }}
        <span v-if="result.policy" class="text-sm font-normal text-[var(--app-color-on-surface-muted)]">/ {{ result.retakeLimit }}</span>
      </div>
      <div class="text-[13px] mt-1 text-[var(--md-sys-color-on-surface-variant)]">
        {{ result.policy ? '补考/重修课程数（含不合格任选）' : '已记录的必修补考/重修门数' }}
      </div>
      <p v-if="result.policy && !result.retakeWithinLimit" class="mt-1 text-[13px] text-[var(--app-color-danger)]">超过上限 {{ result.retakeCount - result.retakeLimit }} 门</p>
    </div>

    <div class="space-y-1.5 text-[13px]">
      <div class="flex flex-wrap items-baseline justify-between gap-1.5">
        <span class="text-[var(--md-sys-color-on-surface-variant)]">{{ result.policy ? '非任选考试成绩' : '必修成绩' }}</span>
        <strong :class="passTone">{{ result.failedCount ? result.failedCount + ' 门未通过' : result.confirmedCount ? '已确认的成绩均合格' : '暂无已确认成绩' }}</strong>
      </div>
      <div v-if="result.pendingCount" class="flex items-baseline justify-between gap-1.5 text-[var(--md-sys-color-on-surface-variant)]">
        <span>待出分</span><strong class="num-tabular">{{ result.pendingCount }} 门</strong>
      </div>
      <div v-if="result.unknownCount" class="flex items-baseline justify-between gap-1.5 text-[var(--md-sys-color-on-surface-variant)]">
        <span>课程信息待核对</span><strong class="num-tabular">{{ result.unknownCount }} 门</strong>
      </div>
    </div>

    <div class="pt-2 border-t border-[var(--md-sys-color-outline-variant)] text-[12px] leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">
      <template v-if="result.policy">
        <p>核对细则第4条的两项成绩条件，不含排名及其他资格条件。</p>
        <a :href="result.policy.reference" target="_blank" rel="noopener noreferrer" class="inline-block mt-1 font-semibold text-[var(--md-sys-color-primary)] underline underline-offset-2">
          查看学院细则 · {{ result.policy.date }}
        </a>
      </template>
      <p v-else>此处仅列本地必修记录，正式条件请查看所在学院对应年级的细则。</p>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue';
import UiBadge from '@/components/ui/UiBadge.vue';

const props = defineProps({ result: { type: Object, required: true } });
const badgeLabel = computed(() => ({
  'met': '当前两项符合',
  'unmet': '有条件未满足',
  'pending': '待确认',
  'rule-unknown': '规则待确认'
}[props.result.status]));
const badgeTone = computed(() => props.result.status === 'met' ? 'success' :
  props.result.status === 'unmet' ? 'danger' : 'outline');
const passTone = computed(() => props.result.failedCount ? 'text-[var(--app-color-danger)]' :
  props.result.confirmedCount && !props.result.pendingCount && !props.result.unknownCount ?
    'text-[var(--app-color-success)]' : 'text-[var(--md-sys-color-on-surface)]');
</script>
