<template>
  <div class="space-y-6">
    <!-- 未登录提示 -->
    <UiCard v-if="showLoginPrompt" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-13 h-13 rounded-2xl bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] flex items-center justify-center mx-auto mb-3.5">
        <Icon name="exam" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1">未登录教务系统</h3>
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mb-5">请登录哈理工教务在线以查询您的考试日程安排与考场位置</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">立即登录</UiButton>
    </UiCard>

    <template v-else>
      <div class="flex flex-wrap items-center justify-between gap-2 text-[13px] text-[var(--md-sys-color-on-surface-variant)] num-tabular">
        <span>
          共获取到 <strong class="font-semibold text-[var(--md-sys-color-on-surface)]">{{ exams.length }}</strong> 门考试安排
        </span>
        <span class="text-[var(--app-color-on-surface-muted)]">上次同步：{{ lastSyncText }}</span>
      </div>

      <p v-if="overlap" class="flex items-start gap-2 rounded-xl px-4 py-3 bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] text-sm">
        <Icon name="exam" customClass="w-4 h-4 shrink-0 mt-0.5" />
        <span>{{ overlap.text }}。请核对两门课的考试安排。</span>
      </p>

      <!-- 临近考试倒计时 -->
      <UiCard title="临近考试倒计时雷达" :bodyClass="upcomingExams.length === 0 ? 'px-6 py-5' : 'p-5 sm:p-6'">
        <div v-if="loading" class="py-8 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
          <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
          正在加载考试日程...
        </div>

        <div v-else-if="upcomingExams.length === 0" class="flex items-center gap-2.5 text-[13px] text-[var(--app-color-on-surface-muted)]">
          <Icon name="check-circle" customClass="w-4 h-4 shrink-0" />
          <span>当前暂无近期考试安排，请关注教务在线通知。</span>
        </div>

        <div v-else class="grid grid-cols-1 sm:grid-cols-[repeat(auto-fill,minmax(300px,368px))] gap-4 sm:gap-5">
          <div
            v-for="ex in upcomingExams"
            :key="ex.courseId + ex.courseName + ex.time"
            :class="[
              'relative overflow-hidden min-h-[148px] rounded-[var(--app-shape-bento)] transition-all duration-200',
              ex.countdownDays <= 3
                ? 'bg-[var(--md-sys-color-error-container)] text-[var(--md-sys-color-on-error-container)]'
                : 'bg-[var(--md-sys-color-surface-container-high)]/70 border border-[var(--app-color-outline-hairline)] text-[var(--md-sys-color-on-surface)]'
            ]"
          >
            <!-- 复刻 Android 端：加大 9 瓣曲奇齿轮并向外偏移裁切，内置大号倒计时数字 -->
            <div
              aria-hidden="true"
              :class="[
                'pointer-events-none absolute w-[148px] h-[148px] flex items-center justify-center select-none',
                gearOnLeft(ex) ? '-left-[40px] pl-[40px]' : '-right-[40px] pr-[40px]',
                gearOnTop(ex) ? '-top-[28px] pt-[28px]' : '-bottom-[28px] pb-[28px]'
              ]"
            >
              <UiOrganicShape
                name="cookie"
                :class="[
                  'absolute inset-0 w-full h-full',
                  ex.countdownDays <= 3
                    ? 'text-[var(--md-sys-color-error)] opacity-20'
                    : 'text-[var(--md-sys-color-primary-container)] opacity-80'
                ]"
              />
              <div
                :class="[
                  'relative z-10 flex flex-col items-center justify-center',
                  ex.countdownDays <= 3
                    ? 'text-[var(--md-sys-color-error)]'
                    : 'text-[var(--md-sys-color-on-primary-container)]'
                ]"
              >
                <span v-if="ex.timeUnknown" class="text-[14px] font-bold">
                  {{ ex.property || '待考' }}
                </span>
                <span v-else-if="ex.countdownDays <= 0" class="text-[26px] font-extrabold leading-none">
                  今天
                </span>
                <template v-else>
                  <span class="text-[36px] leading-[38px] font-extrabold num-tabular">
                    {{ ex.countdownDays }}
                  </span>
                  <span class="text-[12px] font-semibold opacity-85">天后</span>
                </template>
              </div>
            </div>

            <div
              :class="[
                'relative z-10 h-full flex flex-col justify-start py-[16px] text-left items-start',
                gearOnLeft(ex) ? 'pl-[116px] pr-[18px]' : 'pl-[18px] pr-[116px]'
              ]"
            >
              <h4 class="text-[17px] font-bold leading-snug line-clamp-2">{{ ex.courseName }}</h4>

              <div class="mt-2.5 space-y-1.5 text-[13px] opacity-90 flex flex-col items-start">
                <div class="flex items-center gap-1.5 num-tabular">
                  <Icon
                    name="clock"
                    :customClass="[
                      'w-4 h-4 shrink-0',
                      ex.countdownDays <= 3 ? '' : 'text-[var(--md-sys-color-primary)]'
                    ].join(' ')"
                  />
                  <span>{{ ex.time || '时间待定' }}</span>
                </div>
                <div class="flex items-center gap-1.5">
                  <Icon
                    name="map-pin"
                    :customClass="[
                      'w-4 h-4 shrink-0',
                      ex.countdownDays <= 3 ? '' : 'text-[var(--md-sys-color-primary)]'
                    ].join(' ')"
                  />
                  <span class="font-medium">{{ ex.location || '考场待定' }}</span>
                </div>
                <div
                  v-if="ex.property || ex.courseId"
                  class="text-[12px] opacity-72 num-tabular"
                >
                  {{ [ex.property, ex.courseId].filter(Boolean).join(' · ') }}
                </div>
                <div class="pt-0.5">
                  <UiButton size="sm" variant="secondary" @click="exportExamIcs(ex)">
                    加到日历
                  </UiButton>
                </div>
              </div>
            </div>
          </div>
        </div>
      </UiCard>

      <!-- 全部考试日程列表 -->
      <UiCard title="全部考试日程列表" bodyClass="p-0">
        <template #header-action>
          <UiTabs
            :items="[
              { label: '全部', value: 'all' },
              { label: '待考试', value: 'upcoming' },
              { label: '已结束', value: 'finished' }
            ]"
            v-model="examFilter"
          />
        </template>

        <div tabindex="0" role="region" aria-label="考试日程表" class="overflow-x-auto">
          <table class="w-full min-w-[720px] text-left border-collapse text-[13px]">
            <caption class="sr-only">全部考试日程列表</caption>
            <thead>
              <tr class="border-b border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)]/75 text-[var(--md-sys-color-on-surface-variant)] font-semibold">
                <th scope="col" class="p-4 pl-6">课程代码</th>
                <th scope="col" class="p-4">课程名称</th>
                <th scope="col" class="p-4">考试时间</th>
                <th scope="col" class="p-4">考场地点</th>
                <th scope="col" class="p-4">性质</th>
                <th scope="col" class="p-4 pr-6 text-right">状态</th>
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
                <td class="p-4"><UiBadge size="sm" variant="default">{{ e.property }}</UiBadge></td>
                <td class="p-4 pr-6 text-right">
                  <UiBadge size="sm" :variant="e.timeUnknown ? 'default' : e.isUpcoming ? 'warning' : 'outline'">
                    {{ e.timeUnknown ? '时间未知' : e.isUpcoming ? '待开考' : '已结束' }}
                  </UiBadge>
                </td>
              </tr>
              <tr v-if="filteredExams.length === 0">
                <td colspan="6" class="p-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
                  暂无匹配的考试记录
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
import UiBentoCard from '@/components/ui/UiBentoCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiTabs from '@/components/ui/UiTabs.vue';
import UiOrganicShape from '@/components/ui/UiOrganicShape.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useToast } from '@/composables/useToast.js';
import { parseExamDateTime } from '@/utils/examTime.js';
import { buildIcsCalendar, downloadIcs } from '@/utils/ics.js';

const { isLoggedIn, isSessionExpired, openLoginModal } = useSession();
const { exams: cachedExams, syncing, syncMeta, lastSyncText } = useAcademicData();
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
    let sortKey = Number.MAX_SAFE_INTEGER;

    const parsed = parseExamDateTime(e.time);
    if (parsed) {
      timeUnknown = false;
      countdownDays = Math.round((parsed.date.getTime() - todayStart.getTime()) / (1000 * 3600 * 24));
      isUpcoming = countdownDays > 0 || (countdownDays === 0 && (!parsed.end || parsed.end.getTime() >= now.getTime()));
      sortKey = (parsed.start || new Date(parsed.date.getFullYear(), parsed.date.getMonth(), parsed.date.getDate(), 23, 59)).getTime();
    }

    return {
      ...e,
      countdownDays: countdownDays !== null ? countdownDays : 0,
      isUpcoming,
      timeUnknown,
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
  const parsed = parseExamDateTime(ex.time);
  if (!parsed) {
    showToast({ title: '无法导出', message: '该考试的时间无法解析，请核对教务原文', type: 'warning' });
    return;
  }
  const start = parsed.start || new Date(new Date(parsed.date).setHours(8, 0, 0, 0));
  const end = parsed.end || new Date(start.getTime() + 2 * 60 * 60 * 1000);
  const ics = buildIcsCalendar(
    [
      {
        summary: `考试: ${ex.courseName}`,
        location: ex.location || '',
        description: `${ex.property || ''} 时间:${ex.time || ''}`,
        start,
        end,
        alarmMinutes: 30
      }
    ],
    { prodId: '-//BetterHRBUST//Exam//CN' }
  );
  const result = await downloadIcs(`考试_${ex.courseName}.ics`, ics);
  if (result === 'saved') {
    showToast({ title: '日历已导出', message: `${ex.courseName} (${ex.location})`, type: 'success' });
  } else if (result === 'fallback') {
    showToast({ title: '日历已开始下载', message: `${ex.courseName} (${ex.location})，存入浏览器默认下载目录`, type: 'success' });
  }
}
</script>
