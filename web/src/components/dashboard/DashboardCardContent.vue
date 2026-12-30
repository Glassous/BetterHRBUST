<template>
  <!-- 卡片 1：总 GPA 仪表卡（primaryContainer + Cookie 底纹 + 波浪进度条） -->
  <UiBentoCard
    v-if="cardId === 'gpa'"
    :data-weight="1.8"
    tone="primary"
    shape="bento"
    decor-shape="cookie"
    decor-position="bottom-right"
    :decor-size="112"
    :interactive="interactive"
    @click="go('score')"
  >
    <div class="space-y-3">
      <div class="flex items-center justify-between gap-2">
        <span class="text-[13px] font-semibold opacity-85">{{ t('dashCard.totalGpa') }}</span>
        <span class="px-2.5 py-0.5 rounded-[var(--app-shape-badge)] text-[11.5px] font-semibold bg-current/10 num-tabular">
          {{ t('dashCard.weightedShort', { val: stats.gpaAvailable ? stats.weightedAvg.toFixed(1) : '—' }) }}
        </span>
      </div>

      <div class="flex items-baseline gap-1.5">
        <span class="text-[36px] sm:text-[40px] leading-none font-bold tracking-[-0.03em] num-tabular">
          {{ stats.gpaAvailable ? stats.gpa.toFixed(2) : '—' }}
        </span>
        <span class="text-[13px] font-medium opacity-65 num-tabular">/ 5.0</span>
      </div>

      <UiWavyProgress
        v-if="stats.gpaAvailable"
        :progress="Math.min(1, Math.max(0, stats.gpa / 5))"
        tone="primary"
        :label="t('score.gpaProgressAria')"
      />

      <div class="text-[12.5px] opacity-75 num-tabular">
        {{ stats.gpaAvailable ? t('dashCard.gradedReqSummary', { credits: stats.gradedCredits, count: stats.gradedCourseCount }) : t('score.noGradedRequired') }}
      </div>

      <div class="pt-1" @click.stop>
        <GpaCalculationHelp />
      </div>
    </div>
  </UiBentoCard>

  <!-- 卡片 2：学期进度脉冲卡 & 今日剩余课程（严格维持文本结构以保障 E2E /0 门/ 校验） -->
  <UiBentoCard
    v-if="cardId === 'semester'"
    :data-weight="1.5"
    tone="secondary"
    shape="bento"
    decor-shape="soft-burst"
    decor-position="top-right"
    :decor-size="98"
    :interactive="interactive"
    @click="go('timetable')"
  >
    <div class="space-y-3">
      <div class="flex items-center gap-2 text-[13px] font-semibold opacity-85">
        <Icon name="timetable" customClass="w-4 h-4 shrink-0" />
        <span>{{ t('dashCard.termProgress') }}</span>
      </div>

      <div>
        <div class="text-[28px] leading-tight font-bold tracking-tight num-tabular">
          {{ isSchoolHoliday ? t('week.holiday') : formatWeek(currentWeek) }}
        </div>
        <div class="text-[12.5px] opacity-75 mt-0.5 num-tabular">
          {{ isSchoolHoliday ? t('dashCard.termWeeksOnly') : t('dashCard.termWeeksPercent', { pct: Math.min(100, Math.round((currentWeek / 20) * 100)) }) }}
        </div>
      </div>

      <UiWavyProgress
        :progress="isSchoolHoliday ? 0 : Math.min(1, currentWeek / 20)"
        tone="secondary"
        :label="t('dashCard.termProgressAria')"
      />

      <!-- 今日剩余课程遥测条（保持 E2E /0 门/ DOM 结构） -->
      <div class="pt-2.5 border-t border-current/12 flex items-center justify-between gap-2">
        <div class="text-[12.5px] font-medium opacity-80">{{ t('dashboard.todayRemaining') }}</div>
        <div class="text-[15px] font-bold num-tabular">
          {{ todayCourses.length }} <span class="text-[12px] font-normal opacity-75">{{ t('dashCard.coursesLeftUnit') }}</span>
        </div>
      </div>
    </div>
  </UiBentoCard>

  <!-- 卡片 3：近期考试倒计时卡（对标 Android ExamCountdownBentoCard） -->
  <UiBentoCard
    v-if="cardId === 'exam'"
    :data-weight="1.35"
    :tone="examCardTone"
    shape="bento"
    :decor-shape="upcomingExams.length > 0 ? 'clover' : ''"
    decor-position="bottom-right"
    :decor-size="96"
    :interactive="interactive"
    @click="go('exam')"
  >
    <div v-if="upcomingExams.length === 0" class="space-y-3">
      <div class="flex items-center justify-between">
        <UiOrganicIcon icon="exam" shape="clover" tone="tertiary" size="md" />
        <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
      </div>
      <div>
        <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('dashCard.examScheduleTitle') }}</div>
        <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5">{{ t('dashCard.noUpcomingExamsShort') }}</div>
      </div>
    </div>

    <div v-else class="space-y-2.5">
      <div class="flex items-center justify-between gap-2">
        <span class="text-[13px] font-semibold opacity-85">{{ t('dashboard.upcomingExams') }}</span>
        <span
          v-if="nextExamDays <= 3"
          class="px-2.5 py-0.5 rounded-full text-[11px] font-semibold bg-[var(--md-sys-color-error)] text-[var(--md-sys-color-on-error)]"
        >
          {{ t('dashCard.soonBadge') }}
        </span>
        <span
          v-else
          class="px-2.5 py-0.5 rounded-full text-[11px] font-semibold bg-current/10 num-tabular"
        >
          {{ t('program.coursesCount', { n: upcomingExams.length }) }}
        </span>
      </div>

      <div class="flex items-baseline gap-1">
        <span class="text-[36px] leading-none font-bold tracking-tight num-tabular">
          {{ nextExamDays <= 0 ? t('timetable.today') : nextExamDays }}
        </span>
        <span v-if="nextExamDays > 0" class="text-[13px] font-medium opacity-75">{{ t('exam.daysLeftUnit') }}</span>
      </div>

      <div class="pt-1">
        <div class="text-[15px] font-semibold leading-snug line-clamp-2">
          {{ upcomingExams[0].courseName }}
        </div>
        <div class="text-[12.5px] opacity-75 mt-1 truncate num-tabular">
          {{ upcomingExams[0].location || upcomingExams[0].time || t('exam.roomTbd') }}
        </div>
      </div>
    </div>
  </UiBentoCard>

  <!-- 卡片 4：培养方案与学分完成度卡（对标 Android CreditsProgressBentoCard） -->
  <UiBentoCard
    v-if="cardId === 'program'"
    :data-weight="1.45"
    tone="surface"
    shape="bento"
    :interactive="interactive"
    @click="go('program')"
  >
    <div class="space-y-3">
      <div class="flex items-center justify-between">
        <UiOrganicIcon icon="program" shape="arch" tone="primary" size="md" />
        <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
      </div>

      <div>
        <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)]">{{ t('dashCard.programCreditsTitle') }}</div>
        <div class="flex items-baseline gap-1.5 mt-1">
          <span class="text-[30px] leading-tight font-bold text-[var(--md-sys-color-on-surface)] num-tabular">
            {{ creditsProgress.earnedTotal }}
          </span>
          <span class="text-[13px] text-[var(--app-color-on-surface-muted)] num-tabular">
            / {{ creditsProgress.requiredTotal || t('program.pendingSync') }}
          </span>
        </div>
      </div>

      <template v-if="creditsPercent !== null">
        <UiWavyProgress
          :progress="creditsPercent / 100"
          tone="primary"
          :label="t('dashCard.programCreditsAria')"
        />
        <div class="text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">
          {{ t('dashCard.completedPct', { pct: creditsPercent }) }}
        </div>
      </template>
    </div>
  </UiBentoCard>

  <!-- 卡片 5：学业口径核对卡（保留 Web 端学业风险与学位绩点核对） -->
  <UiBentoCard
    v-if="cardId === 'audit'"
    :data-weight="1.5"
    tone="surface"
    shape="bento"
    :interactive="interactive"
    @click="go('score')"
  >
    <div class="space-y-3.5">
      <div class="flex items-center justify-between gap-2">
        <div>
          <div class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('dashCard.auditTitle') }}</div>
          <div class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5">{{ t('dashCard.auditSubtitle') }}</div>
        </div>
        <UiBadge
          size="sm"
          :variant="stats.courseCount === 0 ? 'default' : stats.risk.level === 'none' ? 'success' : 'danger'"
          dot
        >
          {{ stats.courseCount === 0 ? t('dashCard.pendingSyncScores') : stats.risk.label }}
        </UiBadge>
      </div>

      <div class="grid grid-cols-3 gap-2.5 pt-1">
        <div class="p-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
          <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ t('dashboard.degreeGpa') }}</div>
          <div
            class="text-[19px] font-bold num-tabular mt-1"
            :class="!stats.degree.gpaAvailable
              ? 'text-[var(--app-color-on-surface-muted)]'
              : stats.degree.qualified ? 'text-[var(--app-color-success)]' : 'text-[var(--app-color-danger)]'"
          >
            {{ stats.degree.gpaAvailable ? stats.degree.gpa.toFixed(2) : '—' }}
          </div>
        </div>
        <div class="p-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
          <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ stats.recommend.policy ? t('dashCard.retakeCheck') : t('dashCard.reqRetake') }}</div>
          <div
            class="text-[19px] font-bold num-tabular mt-1"
            :class="stats.recommend.policy && !stats.recommend.retakeWithinLimit ? 'text-[var(--app-color-danger)]' : 'text-[var(--md-sys-color-on-surface)]'"
          >
            {{ stats.recommend.courseCount || stats.recommend.retakeCount ? stats.recommend.retakeCount : '—' }}
          </div>
        </div>
        <div class="p-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
          <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ t('dashCard.failedCreditsLabel') }}</div>
          <div
            class="text-[19px] font-bold num-tabular mt-1"
            :class="stats.courseCount === 0
              ? 'text-[var(--app-color-on-surface-muted)]'
              : stats.risk.level === 'none' ? 'text-[var(--md-sys-color-on-surface)]' : 'text-[var(--app-color-danger)]'"
          >
            {{ stats.risk.failedCredits }}
          </div>
        </div>
      </div>
    </div>
  </UiBentoCard>

  <!-- 卡片 6：紧凑 2×2 教务工具卡（对标 Android CompactToolsBentoCard） -->
  <UiBentoCard
    v-if="cardId === 'tools'"
    :data-weight="1.5"
    tone="surface"
    shape="bento"
    padding="sm"
  >
    <div class="grid grid-cols-2 gap-2.5">
      <button
        v-for="tool in compactTools"
        :key="tool.target"
        type="button"
        class="p-3.5 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)] hover:bg-[var(--md-sys-color-surface-container-high)] active:scale-[0.95] transition-all duration-150 cursor-pointer flex flex-col items-center text-center gap-2 group"
        @click="go(tool.target)"
      >
        <div
          class="w-11 h-11 rounded-[var(--md-sys-shape-corner-large)] flex items-center justify-center transition-transform duration-200 group-hover:scale-105"
          :class="tool.tileClass"
        >
          <Icon :name="tool.icon" customClass="w-5 h-5" />
        </div>
        <span class="text-[12.5px] font-semibold text-[var(--md-sys-color-on-surface)] truncate w-full">
          {{ tool.label }}
        </span>
      </button>
    </div>
  </UiBentoCard>

  <!-- 卡片 7：教务动态入口卡 -->
  <UiBentoCard
    v-if="cardId === 'portal'"
    :data-weight="1.15"
    tone="surface"
    shape="bento"
    :interactive="interactive"
    @click="go('portal')"
  >
    <div class="space-y-3">
      <div class="flex items-center justify-between">
        <UiOrganicIcon icon="notice" shape="clover" tone="primary" size="md" />
        <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
      </div>
      <div>
        <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('dashCard.portalTitle') }}</div>
        <div class="text-[12.5px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
          {{ t('dashCard.portalDesc') }}
        </div>
      </div>
    </div>
  </UiBentoCard>

  <!-- 卡片 8：空教室高频入口卡 -->
  <UiBentoCard
    v-if="cardId === 'classroom'"
    :data-weight="1.15"
    tone="surface"
    shape="bento"
    :interactive="interactive"
    @click="go('classroom')"
  >
    <div class="space-y-3">
      <div class="flex items-center justify-between">
        <UiOrganicIcon icon="classroom" shape="arch" tone="secondary" size="md" />
        <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
      </div>
      <div>
        <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('classroom.title') }}</div>
        <div class="text-[12.5px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
          {{ t('dashCard.classroomDesc') }}
        </div>
      </div>
      <span class="inline-flex px-2.5 py-0.5 rounded-[var(--app-shape-badge)] text-[11px] font-medium bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]">
        {{ t('dashCard.studyRecommend') }}
      </span>
    </div>
  </UiBentoCard>

  <!-- 卡片 9：教学进程入口卡 -->
  <UiBentoCard
    v-if="cardId === 'process'"
    :data-weight="1.15"
    tone="surface"
    shape="bento"
    :interactive="interactive"
    @click="go('process')"
  >
    <div class="space-y-3">
      <div class="flex items-center justify-between">
        <UiOrganicIcon icon="process" shape="cookie" tone="tertiary" size="md" />
        <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
      </div>
      <div>
        <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('dashCard.processTitle') }}</div>
        <div class="text-[12.5px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
          {{ t('dashCard.processDesc') }}
        </div>
      </div>
      <span class="inline-flex px-2.5 py-0.5 rounded-[var(--app-shape-badge)] text-[11px] font-medium bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]">
        {{ t('dashCard.calendarView') }}
      </span>
    </div>
  </UiBentoCard>

  <!-- 卡片 10：最新教务通知卡 -->
  <UiBentoCard
    v-if="cardId === 'notice'"
    :data-weight="1.6"
    tone="surface"
    shape="bento"
  >
    <div class="space-y-3">
      <div class="flex items-center justify-between gap-2">
        <UiBadge variant="accent" size="sm">{{ t('dashCard.noticesBadge') }}</UiBadge>
        <button
          type="button"
          class="text-[12px] font-semibold text-[var(--md-sys-color-primary)] hover:underline cursor-pointer"
          @click="go('notice')"
        >
          {{ t('common.all') }} {{ notices.length > 0 ? `(${notices.length})` : '' }} →
        </button>
      </div>

      <div v-if="latestNotices.length === 0" class="text-[13px] text-[var(--app-color-on-surface-muted)] py-2">
        {{ t('dashCard.noNoticesThisWeek') }}
      </div>

      <div v-else class="space-y-1.5">
        <button
          v-for="(n, idx) in latestNotices"
          :key="idx"
          type="button"
          class="w-full text-left p-2.5 -mx-1 rounded-[var(--md-sys-shape-corner-medium)] hover:bg-[var(--md-sys-color-surface-container-low)] transition-colors cursor-pointer"
          @click="go('notice')"
        >
          <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface)] line-clamp-2 leading-snug">
            {{ n.title }}
          </div>
          <div v-if="n.date" class="text-[11.5px] text-[var(--app-color-on-surface-muted)] font-mono num-tabular mt-1">
            {{ n.date }}
          </div>
        </button>
      </div>
    </div>
  </UiBentoCard>
</template>

<script setup>
import GpaCalculationHelp from '@/components/GpaCalculationHelp.vue';
import Icon from '@/components/icons/Icon.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiBentoCard from '@/components/ui/UiBentoCard.vue';
import UiOrganicIcon from '@/components/ui/UiOrganicIcon.vue';
import UiWavyProgress from '@/components/ui/UiWavyProgress.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeek } = useI18n();

const props = defineProps({
  cardId: {
    type: String,
    required: true
  },
  interactive: {
    type: Boolean,
    default: true
  },
  stats: {
    type: Object,
    required: true
  },
  creditsProgress: {
    type: Object,
    default: () => ({})
  },
  creditsPercent: {
    type: Number,
    default: null
  },
  isSchoolHoliday: {
    type: Boolean,
    default: false
  },
  currentWeek: {
    type: Number,
    default: 0
  },
  todayCourses: {
    type: Array,
    default: () => []
  },
  upcomingExams: {
    type: Array,
    default: () => []
  },
  nextExamDays: {
    type: Number,
    default: 0
  },
  examCardTone: {
    type: String,
    default: 'surface'
  },
  latestNotices: {
    type: Array,
    default: () => []
  },
  notices: {
    type: Array,
    default: () => []
  },
  compactTools: {
    type: Array,
    default: () => []
  }
});

const emit = defineEmits(['navigate']);

function go(target) {
  if (!props.interactive) return;
  emit('navigate', target);
}
</script>
