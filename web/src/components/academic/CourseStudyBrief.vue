<template>
  <dl class="space-y-2.5 border-l-2 border-[var(--md-sys-color-outline-variant)] pl-3 text-[13px] leading-5">
    <div>
      <dt class="text-xs font-medium text-[var(--md-sys-color-on-surface-variant)]">考核方式</dt>
      <dd class="mt-0.5 whitespace-pre-line break-words text-[var(--md-sys-color-on-surface)]">{{ assessment || '教务未提供' }}</dd>
    </div>
    <div>
      <dt class="text-xs font-medium" :class="scheduled ? 'text-[var(--md-sys-color-primary)]' : 'text-[var(--md-sys-color-on-surface-variant)]'">
        {{ upcoming?.status === 'ongoing' ? '正在考试' : '下一场考试' }}
      </dt>
      <dd v-if="scheduled" class="mt-0.5 break-words text-[var(--md-sys-color-on-surface)]">
        <span class="font-medium num-tabular">{{ upcoming.exam.time }}</span>
        <span v-if="upcoming.dateOnly" class="text-[var(--md-sys-color-on-surface-variant)]"> · 时段待定</span>
        <span class="block text-[var(--md-sys-color-on-surface-variant)]">{{ upcoming.roomConflict ? '同一时间的考场记录不一致' : upcoming.exam.location || '考场待定' }}</span>
      </dd>
      <dd v-else class="mt-0.5 break-words text-[var(--md-sys-color-on-surface-variant)]">
        {{ upcoming?.status === 'undated' ? '已列入考试日程，时间待定' : upcoming?.status === 'ambiguous' ? '同名课程，缺少可核对的课程号' : '当前记录里没有后续场次' }}
      </dd>
      <dd v-if="upcoming?.status === 'ambiguous' || upcoming?.roomConflict">
        <button type="button" class="inline-flex min-h-11 items-center gap-1 font-medium text-[var(--md-sys-color-primary)] hover:underline" @click="navigateTo('exam')">
          核对考试日程 <span aria-hidden="true">→</span>
        </button>
      </dd>
    </div>
  </dl>
</template>

<script setup>
import { computed } from 'vue';
import { useSession } from '@/composables/useSession.js';
const { navigateTo } = useSession();
const props = defineProps({ assessment: String, upcoming: Object });
const scheduled = computed(() => ['next', 'ongoing'].includes(props.upcoming?.status));
</script>
