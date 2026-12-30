<template>
  <div class="space-y-6">
    <!-- 未登录提示 -->
    <UiCard v-if="showLoginPrompt" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-13 h-13 rounded-2xl bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] flex items-center justify-center mx-auto mb-3.5">
        <Icon name="exam" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1">{{ t('common.notLoggedInTitle') }}</h3>
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mb-5">{{ t('exam.loginPrompt') }}</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">{{ t('common.loginNow') }}</UiButton>
    </UiCard>

    <template v-else>
      <div class="flex flex-wrap items-center justify-between gap-2 text-[13px] text-[var(--md-sys-color-on-surface-variant)] num-tabular">
        <span>
          {{ examHistoryIncomplete ? t('exam.localRecordsPrefix') : t('exam.fetchedPrefix') }} <strong class="font-semibold text-[var(--md-sys-color-on-surface)]">{{ exams.length }}</strong> {{ t('exam.countSuffix') }}
        </span>
        <span class="text-[var(--app-color-on-surface-muted)]">{{ examHistoryIncomplete ? t('exam.lastAttempt') : t('exam.lastSyncLabel') }}{{ lastSyncText }}</span>
      </div>

      <div v-if="examHistoryIncomplete" role="status"
        class="flex gap-2.5 items-start px-3.5 py-3 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--app-color-warning-container)] text-[var(--md-sys-color-on-surface)] text-[13px] leading-relaxed">
        <Icon name="alert" customClass="w-4 h-4 shrink-0 mt-0.5" />
        <span>{{ exams.length ? t('exam.incompleteWithCache') : t('exam.incompleteEmpty') }} {{ t('exam.clickSyncRetry') }}</span>
      </div>

      <p v-if="overlap" class="flex items-start gap-2 rounded-xl px-4 py-3 bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] text-sm">
        <Icon name="exam" customClass="w-4 h-4 shrink-0 mt-0.5" />
        <span>{{ t('exam.overlapWarning', { text: overlap.text }) }}</span>
      </p>

      <!-- 临近考试倒计时 -->
      <UiCard :title="t('exam.radarTitle')" :bodyClass="upcomingExams.length === 0 ? 'px-6 py-5' : 'p-3 sm:p-6'">
        <div v-if="loading" class="py-8 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
          <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
          {{ t('exam.loading') }}
        </div>

        <div v-else-if="upcomingExams.length === 0" class="flex items-center gap-2.5 text-[13px] text-[var(--app-color-on-surface-muted)]">
          <Icon :name="examHistoryIncomplete ? 'alert' : 'check-circle'" customClass="w-4 h-4 shrink-0" />
          <span>{{ examHistoryIncomplete ? t('exam.cannotConfirmUpcoming') : t('exam.noUpcoming') }}</span>
        </div>

        <TransitionGroup v-else name="exam-radar" tag="div" class="exam-radar-grid">
          <article
            v-for="ex in upcomingExams"
            :key="ex.courseId + ex.courseName + ex.time"
            class="exam-radar-card"
            :class="{
              'exam-radar-card--today': !ex.timeUnknown && ex.countdownDays <= 0,
              'exam-radar-card--soon': !ex.timeUnknown && ex.countdownDays > 0 && ex.countdownDays <= 3
            }"
          >
            <!-- 主信息单独排版，日期与考场占整张卡片的宽度，不再被大号装饰挤压。 -->
            <h4 class="exam-radar-title">{{ ex.courseName }}</h4>
            <div class="exam-radar-countdown">
              <UiOrganicShape name="cookie" custom-class="exam-radar-countdown-shape" />
              <div class="exam-radar-countdown-content">
                <span v-if="ex.timeUnknown" class="exam-radar-countdown-word">{{ t('exam.tbd') }}</span>
                <span v-else-if="ex.countdownDays <= 0" class="exam-radar-countdown-word">{{ t('timetable.today') }}</span>
                <template v-else>
                  <span class="exam-radar-countdown-number num-tabular">{{ ex.countdownDays }}</span>
                  <span class="exam-radar-countdown-unit">{{ t('exam.daysLeftUnit') }}</span>
                </template>
              </div>
            </div>

            <div class="exam-radar-details">
              <div class="exam-radar-detail">
                <Icon name="clock" custom-class="w-4 h-4 shrink-0 exam-radar-detail-icon" />
                <span class="num-tabular">{{ ex.time || t('exam.timeTbd') }}<span v-if="ex.phase === 'date-only'" class="exam-radar-meta"> · {{ t('exam.clockTbd') }}</span></span>
              </div>
              <div class="exam-radar-detail">
                <Icon name="map-pin" custom-class="w-4 h-4 shrink-0 exam-radar-detail-icon" />
                <span class="font-medium">{{ ex.location || t('exam.roomTbd') }}</span>
              </div>
            </div>
            <div class="exam-radar-footer">
              <span v-if="ex.property || ex.courseId" class="exam-radar-meta num-tabular">
                {{ [translateCourseType(ex.property), ex.courseId].filter(Boolean).join(' · ') }}
              </span>
              <UiButton size="sm" variant="secondary" custom-class="exam-radar-action" @click="exportExamIcs(ex)">
                <template #prefix><Icon name="calendar" custom-class="exam-radar-action-icon w-4 h-4" /></template>
                {{ t('exam.addToCalendar') }}
              </UiButton>
            </div>
          </article>
        </TransitionGroup>
      </UiCard>

      <!-- 全部考试日程列表 -->
      <UiCard :title="t('exam.allListTitle')" bodyClass="p-0">
        <template #header-action>
          <UiTabs
            :items="[
              { label: t('common.all'), value: 'all' },
              { label: t('exam.upcoming'), value: 'upcoming' },
              { label: t('exam.finished'), value: 'finished' }
            ]"
            v-model="examFilter"
          />
        </template>

        <div tabindex="0" role="region" :aria-label="t('exam.tableAria')" class="overflow-x-auto">
          <table class="w-full min-w-[720px] text-left border-collapse text-[13px]">
            <caption class="sr-only">{{ t('exam.allListTitle') }}</caption>
            <thead>
              <tr class="border-b border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)]/75 text-[var(--md-sys-color-on-surface-variant)] font-semibold">
                <th scope="col" class="p-4 pl-6">{{ t('courseSearch.colCode') }}</th>
                <th scope="col" class="p-4">{{ t('courseSearch.colName') }}</th>
                <th scope="col" class="p-4">{{ t('exam.time') }}</th>
                <th scope="col" class="p-4">{{ t('exam.room') }}</th>
                <th scope="col" class="p-4">{{ t('score.courseType') }}</th>
                <th scope="col" class="p-4 pr-6 text-right">{{ t('common.status') }}</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[var(--app-color-outline-hairline)]">
              <tr
                v-for="e in filteredExams"
                :key="e.courseId + e.time"
                class="hover:bg-[var(--md-sys-color-surface-container-low)]/55 transition-colors"
              >
                <td class="p-4 pl-6 font-mono text-[var(--app-color-on-surface-muted)] num-tabular">{{ e.courseId }}</td>
                <td class="p-4 text-[14px] font-medium text-[var(--md-sys-color-on-surface)]">{{ e.courseName }}</td>
                <td class="p-4 text-[var(--md-sys-color-on-surface-variant)] num-tabular">{{ e.time }}</td>
                <td class="p-4 font-medium text-[var(--md-sys-color-on-surface)]">{{ e.location }}</td>
                <td class="p-4"><UiBadge size="sm" variant="default">{{ translateCourseType(e.property) }}</UiBadge></td>
                <td class="p-4 pr-6 text-right">
                  <UiBadge size="sm" :variant="e.timeUnknown ? 'default' : e.isUpcoming ? 'warning' : 'outline'">
                    {{ e.timeUnknown ? t('exam.timeUnknown') : e.isUpcoming ? t('exam.upcoming') : t('exam.finished') }}
                  </UiBadge>
                </td>
              </tr>
              <tr v-if="filteredExams.length === 0">
                <td colspan="6" class="p-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
                  {{ examHistoryIncomplete && !exams.length ? t('exam.incompleteEmpty') : t('exam.noMatching') }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </UiCard>
    </template>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue';
import { upcomingExamOverlap } from '@/utils/examRoomReminder.js';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiTabs from '@/components/ui/UiTabs.vue';
import UiOrganicShape from '@/components/ui/UiOrganicShape.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useToast } from '@/composables/useToast.js';
import { parseExamDateTime } from '@/utils/examTime.js';
import { buildExamIcsEvent } from '@/utils/examIcs.js';
import { buildIcsCalendar, downloadIcs } from '@/utils/ics.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, translateCourseType } = useI18n();

const { isLoggedIn, isSessionExpired, openLoginModal } = useSession();
const { exams: cachedExams, syncing, syncMeta, lastSyncText, examHistoryIncomplete } = useAcademicData();
const { showToast } = useToast();

const showLoginPrompt = computed(() => !isLoggedIn.value && !isSessionExpired.value);
const examFilter = ref('all');
const examClock = ref(Date.now());
let minuteTick;
onMounted(() => { minuteTick = setInterval(() => { examClock.value = Date.now(); }, 60_000); });
onUnmounted(() => clearInterval(minuteTick));
const overlap = computed(() => isLoggedIn.value && !isSessionExpired.value && !syncing.value
  ? upcomingExamOverlap(cachedExams.value,syncMeta.lastSyncAt,syncMeta.lastError,examClock.value) : null);

const loading = computed(() => syncing.value && cachedExams.value.length === 0);

const exams = computed(() => {
  const now = new Date();
  const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const mapped = (cachedExams.value || []).map(e => {
    let countdownDays = null;
    let isUpcoming = true;
    let timeUnknown = true;
    let phase = '';
    let sortKey = Number.MAX_SAFE_INTEGER;

    const parsed = parseExamDateTime(e.time);
    if (parsed) {
      timeUnknown = false;
      phase = parsed.start ? 'timed' : 'date-only';
      countdownDays = Math.round((parsed.date.getTime() - todayStart.getTime()) / (1000 * 3600 * 24));
      isUpcoming = countdownDays > 0 || (countdownDays === 0 && (!parsed.end || parsed.end.getTime() >= now.getTime()));
      sortKey = (parsed.start || new Date(parsed.date.getFullYear(), parsed.date.getMonth(), parsed.date.getDate(), 23, 59)).getTime();
    }

    return {
      ...e,
      countdownDays: countdownDays !== null ? countdownDays : 0,
      isUpcoming,
      timeUnknown,
      phase,
      _sortKey: sortKey
    };
  });

  // 未开考按开考时间升序（越近越靠前），已结束按时间降序（最近结束的在前）
  return mapped.toSorted((a, b) => {
    if (a.isUpcoming !== b.isUpcoming) return a.isUpcoming ? -1 : 1;
    if (a.isUpcoming) return a._sortKey - b._sortKey;
    return b._sortKey - a._sortKey;
  });
});

const upcomingExams = computed(() => {
  return exams.value.filter(e => e.isUpcoming);
});

const filteredExams = computed(() => {
  if (examFilter.value === 'upcoming') return exams.value.filter(e => e.isUpcoming);
  if (examFilter.value === 'finished') return exams.value.filter(e => !e.isUpcoming);
  return exams.value;
});

async function exportExamIcs(ex) {
  const event = buildExamIcsEvent(ex);
  if (!event) {
    showToast({ title: t('exam.exportFailed'), message: t('exam.exportFailedMsg'), type: 'warning' });
    return;
  }
  const ics = buildIcsCalendar([event], { prodId: '-//BetterHRBUST//Exam//CN' });
  const result = await downloadIcs(`${t('exam.icsPrefix')}_${ex.courseName}.ics`, ics);
  if (result === 'saved') {
    showToast({ title: t('exam.icsExported'), message: `${ex.courseName} (${ex.location})`, type: 'success' });
  } else if (result === 'fallback') {
    showToast({ title: t('exam.icsDownloaded'), message: t('exam.icsDownloadedMsg', { name: ex.courseName, location: ex.location }), type: 'success' });
  }
}
</script>

<style scoped>
/* 按内容区实际宽度，而不是整个窗口宽度排 1/2/3 列；宽屏不留固定宽度空洞。 */
.exam-radar-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 275px), 1fr));
  gap: 16px;
}

.exam-radar-card {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  grid-template-rows: auto 1fr auto;
  grid-template-areas: 'title countdown' 'details details' 'footer footer';
  gap: 12px;
  min-width: 0;
  padding: 16px;
  border: 1px solid var(--app-color-outline-hairline);
  border-radius: var(--app-shape-bento);
  background: var(--md-sys-color-surface-container-high);
  color: var(--md-sys-color-on-surface);
  --radar-accent: var(--md-sys-color-primary);
  --radar-shape: var(--md-sys-color-primary-container);
  --radar-countdown-text: var(--md-sys-color-on-primary-container);
  transition: border-color var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized);
}

.exam-radar-card--today {
  background: var(--app-color-warning-container);
  border-color: var(--app-color-warning-border);
}

.exam-radar-card--today,
.exam-radar-card--soon {
  --radar-accent: var(--app-color-warning);
  --radar-shape: var(--app-color-warning-container);
  --radar-countdown-text: var(--app-color-warning);
}

/* 今天的卡片已有暖色背景；计时徽章加一层语义色而不是用错误色铺满卡片。 */
.exam-radar-card--today .exam-radar-countdown-shape {
  color: color-mix(in srgb, var(--radar-accent) 20%, var(--radar-shape));
}

.exam-radar-card:focus-within {
  border-color: var(--radar-accent);
}

.exam-radar-title {
  grid-area: title;
  align-self: center;
  min-width: 0;
  font-size: var(--md-sys-typescale-title-large-size);
  line-height: 1.3;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.exam-radar-countdown {
  grid-area: countdown;
  position: relative;
  align-self: start;
  display: grid;
  place-items: center;
  width: 72px;
  height: 72px;
  flex-shrink: 0;
}

.exam-radar-countdown-shape {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  color: var(--radar-shape);
}

.exam-radar-countdown-content {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  color: var(--radar-countdown-text);
}

.exam-radar-countdown-word {
  font-size: 17px;
  line-height: 1.2;
  font-weight: 700;
}

.exam-radar-countdown-number {
  font-size: var(--md-sys-typescale-headline-medium-size);
  line-height: 1;
  font-weight: 700;
}

.exam-radar-countdown-unit {
  font-size: var(--md-sys-typescale-label-medium-size);
  line-height: 1.4;
  font-weight: 600;
}

.exam-radar-details {
  grid-area: details;
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  align-self: start;
}

.exam-radar-detail {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  font-size: var(--md-sys-typescale-body-medium-size);
  line-height: 1.5;
  color: var(--md-sys-color-on-surface-variant);
  overflow-wrap: anywhere;
}

.exam-radar-detail-icon {
  margin-top: 2px;
  color: var(--radar-accent);
}

.exam-radar-footer {
  grid-area: footer;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-width: 0;
  padding-top: 10px;
  border-top: 1px solid var(--app-color-outline-hairline);
}

.exam-radar-meta {
  color: var(--md-sys-color-on-surface-variant);
  font-size: var(--md-sys-typescale-label-medium-size);
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.exam-radar-action {
  margin-inline-start: auto;
}

.exam-radar-action-icon {
  transition: transform var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized);
}

.exam-radar-action:focus-visible .exam-radar-action-icon,
.exam-radar-action:hover .exam-radar-action-icon {
  transform: translateY(-2px);
}

/* 同步/时间状态变化时，让新增、消失和重新排序的卡片保持空间连续。 */
.exam-radar-move,
.exam-radar-enter-active,
.exam-radar-leave-active {
  transition: transform var(--md-sys-motion-duration-medium1) var(--md-sys-motion-easing-emphasized),
              opacity var(--md-sys-motion-duration-short4) var(--md-sys-motion-easing-emphasized);
}

.exam-radar-enter-from,
.exam-radar-leave-to {
  opacity: 0;
  transform: translateY(8px);
}

@media (max-width: 639px) {
  .exam-radar-grid { gap: 12px; }
  .exam-radar-card { padding: 14px; gap: 8px; }
  .exam-radar-countdown { width: 60px; height: 60px; }
  .exam-radar-title { font-size: var(--md-sys-typescale-title-medium-size); }
  .exam-radar-details { gap: 4px; }
  .exam-radar-footer { padding-top: 8px; }
}

@media (prefers-reduced-motion: reduce) {
  .exam-radar-card,
  .exam-radar-action-icon,
  .exam-radar-move,
  .exam-radar-enter-active,
  .exam-radar-leave-active {
    transition: none;
  }
  .exam-radar-action:focus-visible .exam-radar-action-icon,
  .exam-radar-action:hover .exam-radar-action-icon {
    transform: none;
  }
}
</style>
