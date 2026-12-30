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
      <UiCard :title="t('exam.radarTitle')" bodyClass="px-6 py-5">
        <div v-if="loading" class="py-8 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
          <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
          {{ t('exam.loading') }}
        </div>

        <div v-else-if="upcomingExams.length === 0" class="flex items-center gap-2.5 text-[13px] text-[var(--app-color-on-surface-muted)]">
          <Icon :name="examHistoryIncomplete ? 'alert' : 'check-circle'" customClass="w-4 h-4 shrink-0" />
          <span>{{ examHistoryIncomplete ? t('exam.cannotConfirmUpcoming') : t('exam.noUpcoming') }}</span>
        </div>

        <div v-else data-exam-radar class="grid grid-cols-1 sm:grid-cols-[repeat(auto-fill,minmax(min(100%,300px),368px))] gap-4 sm:gap-5">
          <div
            v-for="ex in upcomingExams"
            data-exam-card
            :key="ex.courseId + ex.courseName + ex.time"
            :class="[
              'relative overflow-hidden min-h-[148px] rounded-[var(--app-shape-bento)] transition-all duration-200',
              !ex.timeUnknown && ex.countdownDays <= 3
                ? 'bg-[var(--md-sys-color-error-container)] text-[var(--md-sys-color-on-error-container)]'
                : 'bg-[var(--md-sys-color-surface-container-high)] border border-[var(--app-color-outline-hairline)] text-[var(--md-sys-color-on-surface)]'
            ]"
          >
            <!-- 复刻 Android 端：加大 9 瓣曲奇齿轮并向外偏移裁切，内置大号倒计时数字 -->
            <div
              aria-hidden="true"
              :class="[
                'pointer-events-none absolute w-[108px] h-[108px] sm:w-[148px] sm:h-[148px] flex items-center justify-center select-none',
                gearOnLeft(ex) ? '-left-[40px] pl-[40px]' : '-right-[40px] pr-[40px]',
                gearOnTop(ex) ? '-top-[28px] pt-[28px]' : '-bottom-[28px] pb-[28px]'
              ]"
            >
              <UiOrganicShape
                name="cookie"
                :class="[
                  'absolute inset-0 w-full h-full',
                  !ex.timeUnknown && ex.countdownDays <= 3
                    ? 'text-[var(--md-sys-color-error)] opacity-20'
                    : 'text-[var(--md-sys-color-primary-container)] opacity-80'
                ]"
              />
              <div
                :class="[
                  'relative z-10 flex flex-col items-center justify-center',
                  !ex.timeUnknown && ex.countdownDays <= 3
                    ? 'text-[var(--md-sys-color-error)]'
                    : 'text-[var(--md-sys-color-on-primary-container)]'
                ]"
              >
                <span v-if="ex.timeUnknown" class="text-[14px] font-bold">
                  {{ translateCourseType(ex.property) || t('exam.tbd') }}
                </span>
                <span v-else-if="ex.countdownDays <= 0" class="text-[26px] font-extrabold leading-none">
                  {{ t('timetable.today') }}
                </span>
                <template v-else>
                  <span class="text-[36px] leading-[38px] font-extrabold num-tabular">
                    {{ ex.countdownDays }}
                  </span>
                  <span class="text-[12px] font-semibold opacity-85">{{ t('exam.daysLeftUnit') }}</span>
                </template>
              </div>
            </div>

            <div
              data-exam-card-content
              :class="[
                'relative z-10 h-full flex flex-col justify-start py-[16px] text-left items-start break-words',
                gearOnLeft(ex) ? 'pl-[76px] pr-3 sm:pl-[116px] sm:pr-[18px]' : 'pl-3 pr-[76px] sm:pl-[18px] sm:pr-[116px]'
              ]"
            >
              <h4 class="text-[17px] font-bold leading-snug line-clamp-2">{{ ex.courseName }}</h4>

              <div class="mt-2.5 w-full min-w-0 space-y-1.5 text-[13px] opacity-90">
                <div class="flex items-center gap-1.5 min-w-0 num-tabular">
                  <Icon
                    name="clock"
                    :customClass="[
                      'w-4 h-4 shrink-0',
                      !ex.timeUnknown && ex.countdownDays <= 3 ? '' : 'text-[var(--md-sys-color-primary)]'
                    ].join(' ')"
                  />
                  <span class="min-w-0 break-words">{{ ex.time || t('exam.timeTbd') }}<span v-if="ex.phase === 'date-only'"> · {{ t('exam.clockTbd') }}</span></span>
                </div>
                <div class="flex items-start gap-1.5">
                  <Icon
                    name="map-pin"
                    :customClass="[
                      'w-4 h-4 shrink-0',
                      !ex.timeUnknown && ex.countdownDays <= 3 ? '' : 'text-[var(--md-sys-color-primary)]'
                    ].join(' ')"
                  />
                  <span class="min-w-0 break-words font-medium">{{ ex.location || t('exam.roomTbd') }}</span>
                </div>
                <div
                  v-if="ex.property || ex.courseId"
                  class="text-[12px] opacity-72 num-tabular"
                >
                  {{ [translateCourseType(ex.property), ex.courseId].filter(Boolean).join(' · ') }}
                </div>
                <div class="pt-0.5">
                  <UiButton size="sm" variant="secondary" @click="exportExamIcs(ex)">
                    {{ t('exam.addToCalendar') }}
                  </UiButton>
                </div>
              </div>
            </div>
          </div>
        </div>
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

function gearCornerOf(ex) {
  const str = `${ex.courseId || ''}_${ex.courseName || ''}_${ex.time || ''}`;
  let hash = 0;
  for (let i = 0; i < str.length; i++) {
    hash = (Math.imul(31, hash) + str.charCodeAt(i)) | 0;
  }
  return (hash & 0x7fffffff) % 4;
}

function gearOnLeft(ex) {
  const c = gearCornerOf(ex);
  return c === 0 || c === 2;
}

function gearOnTop(ex) {
  const c = gearCornerOf(ex);
  return c === 0 || c === 1;
}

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
