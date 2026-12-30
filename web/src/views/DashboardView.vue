<template>
  <div
    ref="rootRef"
    class="space-y-5 sm:space-y-6"
    :style="monetStyle"
    :data-cover-seed="effectiveMonetEnabled && effectiveCover && effectiveMonetSeed ? effectiveMonetSeed : undefined"
  >
    <!-- 初始认证探测中：MD3E Tonal 骨架屏 -->
    <div v-if="!authChecked && !hasCachedData" class="space-y-5">
      <div class="rounded-[var(--md-sys-shape-corner-extra-large-increased)] bg-[var(--app-color-card-surface)] p-6 space-y-3">
        <UiSkeleton width="9rem" height="1rem" />
        <UiSkeleton height="3.5rem" radius="var(--md-sys-shape-corner-large)" />
      </div>
      <div class="academic-summary-grid grid gap-4 sm:gap-5">
        <div
          v-for="i in 6"
          :key="i"
          class="p-5 rounded-[var(--app-shape-bento)] bg-[var(--app-color-card-surface)] space-y-3"
        >
          <UiSkeleton width="5rem" height="0.875rem" />
          <UiSkeleton width="7rem" height="2rem" />
          <UiSkeleton height="0.75rem" />
        </div>
      </div>
      <div class="p-10 rounded-[var(--app-shape-bento)] bg-[var(--app-color-card-surface)] text-center text-[13px] text-[var(--app-color-on-surface-muted)] flex flex-col items-center gap-3">
        <UiLoadingIndicator size="xl" class="text-[var(--md-sys-color-primary)]" />
        <span>{{ t('dashboard.connectingGateway') }}</span>
      </div>
    </div>

    <!-- 未登录且无离线缓存：集中登录引导 -->
    <div v-else-if="authChecked && !isLoggedIn && !hasCachedData" class="max-w-xl mx-auto py-8">
      <LoginCard />
    </div>

    <!-- 已登录或持离线缓存：对标 Android DashboardScreen 的 M3E Bento 瀑布流 -->
    <template v-else>
      <!-- 1. 顶部风景岛（支持自定义封面 / 可移除顶部组件 / 自定义态编辑框） -->
      <div
        ref="heroWrapRef"
        class="relative rounded-[var(--md-sys-shape-corner-extra-large-increased)]"
        :class="{ 'dashboard-hero-drop': libraryHeaderHover }"
      >
        <DashboardScenicIsland
          :now="now"
          :festival="activeFestival"
          :vacation-theme="scenicVacationTheme"
          :plan="upcomingPlan"
          :is-holiday="isSchoolHoliday"
          :semester-finished="scheduleAdvance.semesterCoursesFinished"
          :is-holiday-egg="isHolidayEgg"
          :editable="isCustomizing"
          :show-greeting="showGreeting"
          :show-courses="showCourses"
          :extra-height="displayExtra"
          :cover-image="effectiveCover"
          :cover-crop="effectiveCoverCrop"
          :cover-kind="effectiveCoverKind"
          :cover-playback="effectiveCoverPlayback"
          :cover-media-src="effectiveCoverMediaSrc"
          :cover-transparent="effectiveCoverTransparent"
          @navigate="onNavigate"
          @remove-greeting="removeHeaderItem('greeting')"
          @remove-courses="removeHeaderItem('courses')"
        >
          <template #hero-actions>
            <button
              ref="menuButtonRef"
              type="button"
              class="inline-flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-full bg-[#0C182B]/[0.46] text-white transition-colors hover:bg-[#0C182B]/[0.62]"
              :aria-expanded="menuOpen ? 'true' : 'false'"
              aria-haspopup="menu"
              :aria-label="t('dashboard.moreOptions')"
              :title="t('dashboard.moreOptions')"
              @click.stop="toggleMenu"
            >
              <svg class="h-4 w-4" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                <circle cx="12" cy="5" r="1.8" />
                <circle cx="12" cy="12" r="1.8" />
                <circle cx="12" cy="19" r="1.8" />
              </svg>
            </button>
          </template>
        </DashboardScenicIsland>
      </div>

      <!-- 顶部图片区高度调节把手（仅自定义态显示，长按后拖动） -->
      <DashboardHeaderResizeHandle
        v-if="isCustomizing && !coverEditorOpen"
        @start="onHeaderResizeStart"
        @delta="onHeaderResizeDelta"
        @end="onHeaderResizeEnd"
      />

      <!-- 2. 核心 Bento 瀑布流网格（保留 .academic-summary-grid 响应容器查询与 2 列缩放校验） -->
      <div ref="gridRef">
        <UiWaterfall grid-class="academic-summary-grid" :max-cols="3">
          <DashboardCardWrapper
            v-for="cardId in visibleCards"
            :key="cardId"
            :card-id="cardId"
            :data-weight="DASHBOARD_CARD_WEIGHTS[cardId] || 1"
            :customizing="isCustomizing"
            :removing="removingCardIds.has(cardId)"
            :dragging="draggingCardId === cardId"
            :placeholder="isCardPlaceholder(cardId)"
            :wobble-duration="CARD_WOBBLE[cardId]?.duration || 3400"
            :wobble-delay="CARD_WOBBLE[cardId]?.delay || 0"
            @remove="removeCardWithAnimation(cardId)"
            @pointerdown="onCardPointerDown(cardId, $event)"
          >
            <DashboardCardContent
              :card-id="cardId"
              v-bind="cardContext"
              :interactive="!isCustomizing"
              @navigate="onNavigate"
            />
          </DashboardCardWrapper>
        </UiWaterfall>
      </div>
    </template>

    <!-- 自定义态右上角固定操作按钮：对号 / 重置预设 / 取消 -->
    <DashboardEditActions
      v-if="isCustomizing && !coverEditorOpen"
      @save="saveCustomize"
      @reset="resetCustomize"
      @cancel="attemptExitCustomize"
    />

    <!-- 底部液态玻璃组件库（仅存在已移除组件时显示） -->
    <DashboardLibrarySheet
      v-if="showLibrarySheet"
      :visible="showLibrarySheet"
      :items="libraryDisplayItems"
      :removed-count="libraryDisplayItems.length"
      :card-context="cardContext"
      :header-preview="headerPreview"
      :dragging-key="libraryDraggingKey"
      @tap="restoreLibraryItemByTap"
      @long-press-start="startLibraryDrag"
    />

    <!-- 封面调整界面 -->
    <DashboardCoverEditor
      v-if="coverEditorOpen"
      :cover="editorCover"
      :crop="editorCrop"
      :monet="editorMonet"
      :busy="coverBusy"
      :kind="editorKind"
      :playback="editorPlayback"
      :media-src="editorMediaUrl"
      :use-page-background="editorUsePageBackground"
      @update:crop="onEditorCropUpdate"
      @update:monet="onEditorMonetUpdate"
      @update:playback="onEditorPlaybackUpdate"
      @file="handleCoverFile"
      @close-save="closeCoverEditorSave"
      @cancel="cancelCoverEditor"
      @restore-default="restoreDefaultCover"
    />

    <!-- 未保存改动退出确认 -->
    <UiModal v-model="showExitDialog" :title="t('dashboard.exitCustomizeTitle')" max-width="sm">
      <p class="text-[13.5px] leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">
        {{ hasUnsavedChanges ? t('dashboard.exitUnsavedBody') : t('dashboard.exitConfirmBody') }}
      </p>
      <template #footer>
        <UiButton variant="text" size="sm" @click="showExitDialog = false">
          {{ hasUnsavedChanges ? t('dashboard.cancelReturn') : t('dashboard.continueEdit') }}
        </UiButton>
        <template v-if="hasUnsavedChanges">
          <UiButton variant="outlined" size="sm" @click="discardExit">{{ t('dashboard.discardExit') }}</UiButton>
          <UiButton variant="primary" size="sm" @click="saveCustomize">{{ t('dashboard.saveAndExit') }}</UiButton>
        </template>
        <UiButton v-else variant="primary" size="sm" @click="discardExit">{{ t('dashboard.exit') }}</UiButton>
      </template>
    </UiModal>

    <!-- 顶部更多菜单（Teleport 到 body，避免被顶部风景岛 overflow-hidden 裁切） -->
    <Teleport to="body">
      <div
        v-if="menuOpen"
        ref="menuPanelRef"
        class="dashboard-menu"
        :style="menuStyle"
        role="menu"
        :aria-label="t('dashboard.menuAria')"
        @pointerdown.stop
      >
        <button type="button" class="dashboard-menu-item" role="menuitem" @click="openCoverEditor">
          <span class="dashboard-menu-icon"><Icon name="edit" customClass="w-4 h-4" /></span>
          <span class="flex-1 text-left">{{ t('dashboard.editCover') }}</span>
        </button>
        <div v-if="coverDataUrl" class="dashboard-menu-item dashboard-menu-toggle">
          <span class="dashboard-menu-icon"><Icon name="sparkles" customClass="w-4 h-4" /></span>
          <span class="flex-1 text-left">{{ t('settings.dynamicColor') }}</span>
          <UiSwitch
            size="sm"
            :model-value="monetEnabled"
            :aria-label="t('settings.dynamicColor')"
            @update:model-value="onMenuMonetChange"
          />
        </div>
        <button type="button" class="dashboard-menu-item" role="menuitem" @click="enterCustomizeFromMenu">
          <span class="dashboard-menu-icon"><Icon name="dashboard" customClass="w-4 h-4" /></span>
          <span class="flex-1 text-left">{{ t('dashboard.customizeHome') }}</span>
        </button>
      </div>
    </Teleport>

    <!-- 拖拽一镜到底悬浮层（卡片排序 / 组件库长按拖入） -->
    <Teleport to="body">
      <div v-if="dragOverlay" class="dashboard-drag-overlay" :style="dragOverlayStyle" aria-hidden="true">
        <div class="dashboard-drag-overlay-inner">
          <DashboardLibraryItemPreview
            :item="dragOverlay.item"
            :card-context="cardContext"
            :header-preview="headerPreview"
          />
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiSkeleton from '@/components/ui/UiSkeleton.vue';
import UiSwitch from '@/components/ui/UiSwitch.vue';
import UiWaterfall from '@/components/ui/UiWaterfall.vue';
import Icon from '@/components/icons/Icon.vue';
import LoginCard from '@/components/auth/LoginCard.vue';
import DashboardScenicIsland from '@/components/dashboard/DashboardScenicIsland.vue';
import DashboardCardContent from '@/components/dashboard/DashboardCardContent.vue';
import DashboardCardWrapper from '@/components/dashboard/DashboardCardWrapper.vue';
import DashboardHeaderResizeHandle from '@/components/dashboard/DashboardHeaderResizeHandle.vue';
import DashboardEditActions from '@/components/dashboard/DashboardEditActions.vue';
import DashboardLibrarySheet from '@/components/dashboard/DashboardLibrarySheet.vue';
import DashboardLibraryItemPreview from '@/components/dashboard/DashboardLibraryItemPreview.vue';
import DashboardCoverEditor from '@/components/dashboard/DashboardCoverEditor.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useTheme } from '@/composables/useTheme.js';
import { useToast } from '@/composables/useToast.js';
import { useDashboardLayout } from '@/composables/useDashboardLayout.js';
import { useDashboardCover } from '@/composables/useDashboardCover.js';
import { buildAcademicStats, computeCreditsProgress } from '@/services/academic/stats.js';
import { getCourseTimeRange, hasCourseEnded } from '@/utils/periodTimes.js';
import { isCourseActiveInWeek } from '@/utils/courseWeeks.js';
import { buildEffectiveTimetableCells } from '@/utils/timetableOverrides.js';
import { resolveScheduleAdvance } from '@/utils/timetableDates.js';
import { resolveDashboardUpcoming } from '@/utils/dashboardUpcoming.js';
import { teachingWeekOn } from '@/utils/schoolCalendar.js';
import { parseExamDateTime } from '@/utils/examTime.js';
import { prefersReducedMotion } from '@/utils/motion.js';
import {
  DASHBOARD_CARD_IDS,
  DASHBOARD_CARD_WEIGHTS,
  DASHBOARD_LIBRARY_PEEK_HEIGHT,
  clampExtraHeight,
  computeAutoScrollVelocity,
  maxExtraForViewport,
  moveToEnd,
  moveToVisibleIndex,
  removedLibraryItems
} from '@/utils/dashboardCustomization.js';
import {
  COVER_JPEG_QUALITY,
  COVER_KINDS,
  COVER_MAX_EDGE,
  DEFAULT_COVER_CROP,
  computeSeedFromDataUrl,
  normalizeCoverCrop,
  normalizeCoverPlayback,
  prepareCoverMedia
} from '@/utils/dashboardCover.js';
import { deriveMonetPalette, paletteToCssVars } from '@/utils/coverColor.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeekday, formatWeek } = useI18n();

const emit = defineEmits(['navigate']);

const { isLoggedIn, authChecked, currentWeek, semesterTeachingWeeks, isSchoolHoliday, userProfile } = useSession();
// 登录后数据全部走本地缓存，仅顶栏刷新按钮与每日首次打开会触网
const {
  scores,
  plan,
  timetableCombine,
  timetableReschedules,
  timetableCustomCourses,
  timetableCancelledCourses,
  exams,
  notices,
  hasCachedData
} = useAcademicData();

const { isDark } = useTheme();
const { showToast } = useToast();

const {
  isCustomizing,
  draftOrder,
  draftHidden,
  draftExtra,
  activeOrder,
  activeHidden,
  activeExtra,
  hasChanges,
  enterCustomize,
  setDraftOrder,
  hideDraftItem,
  showDraftItem,
  resetDraft,
  persistDraft,
  discardCustomize
} = useDashboardLayout();

const {
  coverDataUrl,
  coverCrop,
  coverSeed,
  coverKind,
  coverPlayback,
  coverTransparent,
  coverMediaBlob,
  coverMediaUrl,
  monetEnabled,
  persistCoverState,
  setMonetEnabled,
  setCoverSeed,
  clearCover
} = useDashboardCover();

const rootRef = ref(null);
const heroWrapRef = ref(null);
const gridRef = ref(null);
const menuButtonRef = ref(null);
const menuPanelRef = ref(null);

const viewportHeight = ref(typeof window !== 'undefined' ? window.innerHeight : 900);
const maxExtra = computed(() => maxExtraForViewport(viewportHeight.value));
const displayExtra = computed(() => clampExtraHeight(activeExtra.value, maxExtra.value));

const visibleCards = computed(() => activeOrder.value.filter(id => !activeHidden.value.has(id)));
const showGreeting = computed(() => !activeHidden.value.has('greeting'));
const showCourses = computed(() => !activeHidden.value.has('courses'));

const stats = computed(() => buildAcademicStats(scores.value, { profile: userProfile }));

// 与"培养方案与学分"页共用同一函数，保证两页数据完全一致
const creditsProgress = computed(() =>
  computeCreditsProgress(scores.value, plan.value?.groups || [], {
    planTotalCredits: plan.value?.totalRequiredCredits
  })
);

const creditsPercent = computed(() => {
  const earned = Number(creditsProgress.value?.earnedTotal);
  const req = Number(creditsProgress.value?.requiredTotal);
  if (!Number.isFinite(earned) || !Number.isFinite(req) || req <= 0) return null;
  return Math.min(100, Math.round((earned / req) * 100));
});

const now = ref(new Date());
const clock = setInterval(() => { now.value = new Date(); }, 30_000);

const currentDayIndex = computed(() => now.value.getDay() || 7);

const todayCourses = computed(() => {
  if (isSchoolHoliday.value) return [];
  const cells = buildEffectiveTimetableCells({
    rawCells: timetableCombine.value?.cells || [],
    week: currentWeek.value,
    viewMode: 'combine',
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value
  });
  return cells
    .filter(
      c =>
        !c.isMovedOut &&
        c.day === currentDayIndex.value &&
        isCourseActiveInWeek(c, currentWeek.value) &&
        !hasCourseEnded(c, now.value, 'combine')
    )
    .toSorted((a, b) => {
      const ta = getCourseTimeRange(a, 'combine')?.startMinutes ?? a.sectionIndex * 100;
      const tb = getCourseTimeRange(b, 'combine')?.startMinutes ?? b.sectionIndex * 100;
      return ta - tb;
    });
});

const scheduleAdvance = computed(() =>
  resolveScheduleAdvance({
    rawCells: timetableCombine.value?.cells || [],
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value,
    cancelledCourses: timetableCancelledCourses.value,
    exams: exams.value,
    currentWeek: currentWeek.value,
    semesterTeachingWeeks: semesterTeachingWeeks.value,
    isSchoolHoliday: isSchoolHoliday.value,
    now: now.value,
    weekForDate: teachingWeekOn
  })
);

const upcomingPlan = computed(() =>
  resolveDashboardUpcoming({
    rawCells: timetableCombine.value?.cells || [],
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value,
    cancelledCourses: timetableCancelledCourses.value,
    exams: exams.value,
    currentWeek: currentWeek.value,
    semesterTeachingWeeks: semesterTeachingWeeks.value,
    now: now.value,
    weekForDate: teachingWeekOn,
    advance: scheduleAdvance.value
  })
);

const activeFestival = computed(() => scheduleAdvance.value.activeFestival);

const hasTimetableData = computed(() =>
  (timetableCombine.value?.cells?.length || 0) > 0 ||
  (timetableCombine.value?.unarranged?.length || 0) > 0 ||
  (timetableCustomCourses.value?.length || 0) > 0
);
const isHolidayEgg = computed(() =>
  hasTimetableData.value &&
  !upcomingPlan.value &&
  (isSchoolHoliday.value || scheduleAdvance.value.semesterCoursesFinished) &&
  upcomingExams.value.length === 0
);

const scenicVacationTheme = computed(() => {
  if (activeFestival.value) return '';
  const finished = isSchoolHoliday.value ||
    (hasTimetableData.value && scheduleAdvance.value.semesterCoursesFinished);
  if (!finished || scheduleAdvance.value.hasUpcomingExams) return '';
  return scheduleAdvance.value.holidaySeason;
});

function isUpcomingExam(exam) {
  if (!exam.time) return true;
  const parsed = parseExamDateTime(exam.time);
  if (!parsed) return true;

  const today = new Date(now.value.getFullYear(), now.value.getMonth(), now.value.getDate());
  if (parsed.date > today) return true;
  if (parsed.date < today) return false;
  return !parsed.end || parsed.end.getTime() >= now.value.getTime();
}

const upcomingExams = computed(() => {
  return (exams.value || [])
    .filter(isUpcomingExam)
    .toSorted((a, b) => {
      const pa = parseExamDateTime(a.time);
      const pb = parseExamDateTime(b.time);
      const ta = pa ? (pa.start || pa.date).getTime() : Number.MAX_SAFE_INTEGER;
      const tb = pb ? (pb.start || pb.date).getTime() : Number.MAX_SAFE_INTEGER;
      return ta - tb;
    });
});

const nextExamDays = computed(() => {
  const first = upcomingExams.value[0];
  if (!first?.time) return 0;
  const parsed = parseExamDateTime(first.time);
  if (!parsed) return 0;
  const today = new Date(now.value.getFullYear(), now.value.getMonth(), now.value.getDate());
  return Math.max(0, Math.round((parsed.date.getTime() - today.getTime()) / (1000 * 3600 * 24)));
});

const examCardTone = computed(() => {
  if (upcomingExams.value.length === 0) return 'surface';
  return nextExamDays.value <= 3 ? 'error' : 'tertiary';
});

const latestNotices = computed(() => (notices.value || []).slice(0, 3));

const compactTools = computed(() => [
  {
    label: t('dashboard.toolCourses'),
    icon: 'course',
    target: 'course',
    tileClass: 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'
  },
  {
    label: t('dashboard.toolEvaluation'),
    icon: 'evaluation',
    target: 'evaluation',
    tileClass: 'bg-[var(--md-sys-color-tertiary-container)] text-[var(--md-sys-color-on-tertiary-container)]'
  },
  {
    label: t('dashboard.toolResources'),
    icon: 'resources',
    target: 'resources',
    tileClass: 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
  },
  {
    label: t('dashboard.toolCourseSearch'),
    icon: 'search',
    target: 'course-search',
    tileClass: 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-primary)]'
  }
]);

const cardContext = computed(() => ({
  stats: stats.value,
  creditsProgress: creditsProgress.value,
  creditsPercent: creditsPercent.value,
  isSchoolHoliday: isSchoolHoliday.value,
  currentWeek: currentWeek.value,
  todayCourses: todayCourses.value,
  upcomingExams: upcomingExams.value,
  nextExamDays: nextExamDays.value,
  examCardTone: examCardTone.value,
  latestNotices: latestNotices.value,
  notices: notices.value || [],
  compactTools: compactTools.value
}));

const headerPreview = computed(() => {
  const date = now.value;
  const hour = date.getHours();
  let base;
  if (hour < 6) base = t('dashboard.greetingNight');
  else if (hour < 11) base = t('dashboard.greetingMorning');
  else if (hour < 14) base = t('dashboard.greetingNoon');
  else if (hour < 18) base = t('dashboard.greetingAfternoon');
  else base = t('dashboard.greetingEvening');
  const name = String(userProfile.realName || '').trim();
  const greeting = name ? t('dashboard.greetingWithName', { base, name }) : base;
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  const dateText = `${mm}-${dd}  ${formatWeekday(date.getDay() || 7)}`;
  const weekText = isSchoolHoliday.value ? t('week.holiday') : formatWeek(currentWeek.value);
  const festival = activeFestival.value;
  const planValue = upcomingPlan.value;
  const firstCourse = planValue?.courses?.[0];
  let courseTitle;
  if (firstCourse?.courseName) courseTitle = firstCourse.courseName;
  else if (isSchoolHoliday.value || scheduleAdvance.value.semesterCoursesFinished) courseTitle = t('dashboard.happyHoliday');
  else courseTitle = t('dashboard.noMoreToday');
  return {
    greeting,
    dateText,
    weekText,
    festivalTitle: festival?.title || '',
    festivalSubtitle: festival?.subtitle || '',
    courseTitle,
    coursePrefix: planValue?.headerPrefix || t('dashboard.todayFocus'),
    courseSubtitle: firstCourse?.location || planValue?.pillLabel || ''
  };
});

const CARD_WOBBLE = Object.fromEntries(
  DASHBOARD_CARD_IDS.map(id => {
    let seed = 0;
    for (let i = 0; i < id.length; i += 1) seed = (seed * 31 + id.charCodeAt(i)) >>> 0;
    return [id, { duration: 3000 + (seed % 7) * 180, delay: -(seed % 900) }];
  })
);

/* ---------------- 封面与莫奈取色 ---------------- */
const coverEditorOpen = ref(false);
const editorCover = ref('');
const editorCrop = ref({ ...DEFAULT_COVER_CROP });
const editorSeed = ref('');
const editorMonet = ref(false);
const editorKind = ref(COVER_KINDS.STATIC);
const editorPlayback = ref('loop');
const editorTransparent = ref(false);
const editorMediaBlob = ref(null);
const editorMediaUrl = ref('');
let editorOwnsMediaUrl = false;
const coverBusy = ref(false);

const effectiveCover = computed(() => (coverEditorOpen.value ? editorCover.value : coverDataUrl.value));
const effectiveCoverCrop = computed(() => (coverEditorOpen.value ? editorCrop.value : coverCrop.value));
const effectiveCoverKind = computed(() => {
  if (!coverEditorOpen.value) {
    return coverKind.value === COVER_KINDS.STATIC ? COVER_KINDS.STATIC : (coverMediaUrl.value ? coverKind.value : COVER_KINDS.STATIC);
  }
  if (editorKind.value === COVER_KINDS.STATIC) return COVER_KINDS.STATIC;
  return editorMediaUrl.value ? editorKind.value : COVER_KINDS.STATIC;
});
const effectiveCoverPlayback = computed(() => (coverEditorOpen.value ? editorPlayback.value : coverPlayback.value));
const effectiveCoverTransparent = computed(() => (coverEditorOpen.value ? editorTransparent.value : coverTransparent.value));
const editorUsePageBackground = computed(() => editorKind.value === COVER_KINDS.ANIMATED || editorTransparent.value);
const effectiveCoverMediaSrc = computed(() => (coverEditorOpen.value ? editorMediaUrl.value : coverMediaUrl.value));
const effectiveMonetEnabled = computed(() => (coverEditorOpen.value ? editorMonet.value : monetEnabled.value));
const effectiveMonetSeed = computed(() => (coverEditorOpen.value ? editorSeed.value : coverSeed.value));

const monetStyle = computed(() => {
  if (!effectiveMonetEnabled.value || !effectiveCover.value || !effectiveMonetSeed.value) return undefined;
  return paletteToCssVars(deriveMonetPalette(effectiveMonetSeed.value, isDark.value));
});

async function ensureEditorSeed() {
  const source = editorCover.value;
  if (!source) return;
  const seed = await computeSeedFromDataUrl(source);
  if (coverEditorOpen.value && editorCover.value === source && !editorSeed.value) {
    editorSeed.value = seed;
  }
}

function scrollDashboardToTop() {
  const container = resolveScrollContainer();
  if (!container) return;
  try {
    container.scrollTo({ top: 0, behavior: prefersReducedMotion() ? 'auto' : 'smooth' });
  } catch {
    container.scrollTop = 0;
  }
}

function setEditorMediaUrl(url, owns) {
  if (editorOwnsMediaUrl && editorMediaUrl.value) {
    try { URL.revokeObjectURL(editorMediaUrl.value); } catch { /* ignore */ }
  }
  editorMediaUrl.value = url || '';
  editorOwnsMediaUrl = !!owns;
}

function resetEditorState() {
  setEditorMediaUrl('', false);
  editorCover.value = '';
  editorCrop.value = { ...DEFAULT_COVER_CROP };
  editorSeed.value = '';
  editorMonet.value = false;
  editorKind.value = COVER_KINDS.STATIC;
  editorPlayback.value = 'loop';
  editorTransparent.value = false;
  editorMediaBlob.value = null;
}

function openCoverEditor() {
  menuOpen.value = false;
  if (isCustomizing.value) return;
  editorCover.value = coverDataUrl.value;
  editorCrop.value = normalizeCoverCrop(coverCrop.value);
  editorSeed.value = coverSeed.value;
  editorMonet.value = monetEnabled.value;
  editorKind.value = coverKind.value;
  editorPlayback.value = coverPlayback.value;
  editorTransparent.value = coverTransparent.value;
  editorMediaBlob.value = coverMediaBlob.value;
  setEditorMediaUrl(coverMediaUrl.value, false);
  coverEditorOpen.value = true;
  scrollDashboardToTop();
  if (editorCover.value && !editorSeed.value) ensureEditorSeed();
}

async function closeCoverEditorSave() {
  if (coverBusy.value) return;
  const kind = editorKind.value;
  const hasDynamicMedia = kind !== COVER_KINDS.STATIC && !!(editorMediaBlob.value || editorMediaUrl.value);
  const ok = await persistCoverState({
    cover: editorCover.value,
    crop: editorCrop.value,
    seed: editorSeed.value,
    monet: editorMonet.value,
    kind: hasDynamicMedia ? kind : COVER_KINDS.STATIC,
    playback: editorPlayback.value,
    mediaBlob: editorMediaBlob.value,
    keepMedia: hasDynamicMedia && !!coverMediaBlob.value && editorMediaBlob.value === coverMediaBlob.value,
    transparent: editorTransparent.value
  });
  if (!ok) {
    showToast({ title: t('dashboard.coverSaveFailed'), message: t('dashboard.coverSaveFailedMsg'), type: 'error' });
    return;
  }
  coverEditorOpen.value = false;
  resetEditorState();
}

function cancelCoverEditor() {
  if (coverBusy.value) return;
  // 取消：丢弃本次编辑草稿，恢复进入前的已有封面状态（不写回任何持久化数据）。
  coverEditorOpen.value = false;
  resetEditorState();
  showToast({ title: t('dashboard.coverCancelled'), type: 'info' });
}

function restoreDefaultCover() {
  if (coverBusy.value) return;
  clearCover();
  coverEditorOpen.value = false;
  resetEditorState();
  showToast({ title: t('dashboard.coverRestored'), type: 'success' });
}

async function handleCoverFile(file) {
  if (!file) return;
  coverBusy.value = true;
  try {
    const result = await prepareCoverMedia(file, {
      maxEdge: COVER_MAX_EDGE,
      quality: COVER_JPEG_QUALITY
    });
    editorCover.value = result.dataUrl;
    editorCrop.value = { ...DEFAULT_COVER_CROP };
    editorSeed.value = result.seed;
    editorKind.value = result.kind;
    editorPlayback.value = 'loop';
    editorTransparent.value = !!result.transparent;
    editorMediaBlob.value = result.blob || null;
    if (result.blob) {
      setEditorMediaUrl(URL.createObjectURL(result.blob), true);
    } else {
      setEditorMediaUrl('', false);
    }
  } catch (error) {
    showToast({ title: t('dashboard.coverProcessFailed'), message: error?.message || t('dashboard.coverProcessFailedMsg'), type: 'error' });
  } finally {
    coverBusy.value = false;
  }
}

function onEditorCropUpdate(value) {
  editorCrop.value = normalizeCoverCrop(value);
}

function onEditorMonetUpdate(value) {
  editorMonet.value = !!value;
}

function onEditorPlaybackUpdate(value) {
  editorPlayback.value = normalizeCoverPlayback(value);
}

async function onMenuMonetChange(value) {
  if (!coverDataUrl.value) return;
  const next = !!value;
  setMonetEnabled(next);
  if (next && !coverSeed.value) {
    const source = coverDataUrl.value;
    const seed = await computeSeedFromDataUrl(source);
    if (seed && coverDataUrl.value === source && !coverSeed.value) setCoverSeed(seed);
  }
}

/* ---------------- 顶部菜单 ---------------- */
const menuOpen = ref(false);
const menuStyle = ref({});

function openMenu() {
  const btn = menuButtonRef.value;
  if (!btn) return;
  const rect = btn.getBoundingClientRect();
  const estimatedHeight = 196;
  const margin = 12;
  const right = Math.max(margin, window.innerWidth - rect.right);
  let top = rect.bottom + 8;
  if (top + estimatedHeight > window.innerHeight - margin) {
    top = Math.max(margin, rect.top - estimatedHeight - 8);
  }
  menuStyle.value = {
    position: 'fixed',
    top: `${Math.round(top)}px`,
    right: `${Math.round(right)}px`,
    zIndex: 86
  };
  menuOpen.value = true;
}

function toggleMenu() {
  if (menuOpen.value) {
    menuOpen.value = false;
    return;
  }
  openMenu();
}

function onDocPointerDown(event) {
  if (!menuOpen.value) return;
  const panel = menuPanelRef.value;
  const btn = menuButtonRef.value;
  if (panel && panel.contains(event.target)) return;
  if (btn && btn.contains(event.target)) return;
  menuOpen.value = false;
}

function onDocKeydown(event) {
  if (event.key !== 'Escape') return;
  if (coverEditorOpen.value) return;
  if (showExitDialog.value) return;
  if (menuOpen.value) {
    menuOpen.value = false;
    event.preventDefault();
    return;
  }
  if (isCustomizing.value) {
    event.preventDefault();
    attemptExitCustomize();
  }
}

function onWindowResize() {
  viewportHeight.value = window.innerHeight;
  if (menuOpen.value) menuOpen.value = false;
}

function onContainerScroll() {
  if (menuOpen.value) menuOpen.value = false;
}

function enterCustomizeFromMenu() {
  menuOpen.value = false;
  if (coverEditorOpen.value) return;
  enterCustomize();
  removingCardIds.value = new Set();
}

/* ---------------- 自定义编辑状态 ---------------- */
const showExitDialog = ref(false);
const removingCardIds = ref(new Set());
const removeTimers = new Set();

const hasUnsavedChanges = computed(() => hasChanges.value || removingCardIds.value.size > 0);

function clearRemoveTimers() {
  for (const timer of removeTimers) window.clearTimeout(timer);
  removeTimers.clear();
}

function saveCustomize() {
  if (removingCardIds.value.size) {
    for (const id of removingCardIds.value) hideDraftItem(id);
    removingCardIds.value = new Set();
  }
  clearRemoveTimers();
  cancelActiveDrags();
  persistDraft(maxExtra.value);
  showExitDialog.value = false;
}

function discardExit() {
  clearRemoveTimers();
  removingCardIds.value = new Set();
  cancelActiveDrags();
  discardCustomize();
  showExitDialog.value = false;
}

function attemptExitCustomize() {
  if (!isCustomizing.value) return;
  if (hasUnsavedChanges.value) {
    showExitDialog.value = true;
    return;
  }
  discardExit();
}

function resetCustomize() {
  cancelActiveDrags();
  clearRemoveTimers();
  removingCardIds.value = new Set();
  applyGridMutation(() => resetDraft());
}

function removeHeaderItem(id) {
  if (!isCustomizing.value || draftHidden.value.has(id)) return;
  applyGridMutation(() => hideDraftItem(id));
}

function removeCardWithAnimation(cardId) {
  if (!isCustomizing.value || removingCardIds.value.has(cardId) || draftHidden.value.has(cardId)) return;
  const next = new Set(removingCardIds.value);
  next.add(cardId);
  removingCardIds.value = next;
  const timer = window.setTimeout(() => {
    removeTimers.delete(timer);
    if (!isCustomizing.value) {
      const cleared = new Set(removingCardIds.value);
      cleared.delete(cardId);
      removingCardIds.value = cleared;
      return;
    }
    applyGridMutation(() => {
      hideDraftItem(cardId);
      const cleared = new Set(removingCardIds.value);
      cleared.delete(cardId);
      removingCardIds.value = cleared;
    });
  }, 190);
  removeTimers.add(timer);
}

function restoreLibraryItemByTap(item) {
  if (!isCustomizing.value || !item) return;
  if (item.type === 'header') {
    if (!draftHidden.value.has(item.id)) return;
    applyGridMutation(() => showDraftItem(item.id));
    return;
  }
  applyGridMutation(() => {
    showDraftItem(item.id);
    setDraftOrder(moveToEnd(draftOrder.value, item.id));
  });
}

/* ---------------- 网格 FLIP 补位动画 ---------------- */
const cardAnimations = new WeakMap();

function captureCardRects() {
  const map = new Map();
  if (!gridRef.value) return map;
  const nodes = gridRef.value.querySelectorAll('[data-card-id]');
  for (const el of nodes) {
    const id = el.getAttribute('data-card-id');
    if (!id) continue;
    map.set(id, el.getBoundingClientRect());
  }
  return map;
}

function animateGridReflow(before) {
  if (!gridRef.value || !before.size) return;
  if (prefersReducedMotion()) return;
  const nodes = gridRef.value.querySelectorAll('[data-card-id]');
  for (const el of nodes) {
    const id = el.getAttribute('data-card-id');
    const oldRect = id ? before.get(id) : null;
    if (!oldRect) continue;
    const rect = el.getBoundingClientRect();
    const dx = oldRect.left - rect.left;
    const dy = oldRect.top - rect.top;
    if (Math.abs(dx) < 0.5 && Math.abs(dy) < 0.5) continue;
    if (typeof el.animate !== 'function') continue;
    const previous = cardAnimations.get(el);
    if (previous) previous.cancel();
    const animation = el.animate(
      [
        { transform: `translate(${dx}px, ${dy}px)` },
        { transform: 'translate(0, 0)' }
      ],
      {
        duration: 260,
        easing: 'cubic-bezier(0.2, 0, 0, 1)'
      }
    );
    cardAnimations.set(el, animation);
    animation.addEventListener('finish', () => {
      if (cardAnimations.get(el) === animation) cardAnimations.delete(el);
    });
  }
}

async function applyGridMutation(mutator) {
  const before = captureCardRects();
  mutator();
  await nextTick();
  animateGridReflow(before);
}

/* ---------------- 拖拽排序 / 组件库拖入 ---------------- */
const draggingCardId = ref('');
const cardDrag = ref(null);
const libraryDrag = ref(null);
const libraryCardInGrid = ref(false);
const libraryHeaderHover = ref(false);
const latestPointer = { x: 0, y: 0 };

let scrollContainer = null;
let autoScrollRaf = 0;
let autoScrollLastTs = 0;
let dragWindow = null;
let touchPreventAttached = false;
let cardGesture = null;
let lastReorderAt = 0;

function findScrollContainer() {
  const root = rootRef.value;
  if (!root) return document.querySelector('#main-content') || document.scrollingElement || null;
  let el = root.parentElement;
  while (el && el !== document.body && el !== document.documentElement) {
    const style = window.getComputedStyle(el);
    if (/(auto|scroll|overlay)/.test(style.overflowY) && el.scrollHeight > el.clientHeight + 1) {
      return el;
    }
    el = el.parentElement;
  }
  return document.querySelector('#main-content') || document.scrollingElement || null;
}

function resolveScrollContainer() {
  scrollContainer = findScrollContainer();
  return scrollContainer;
}

function getSheetBottomInset(containerRect) {
  // 组件库拖拽时面板已强制收起，使用收起后的窥视高度，避免展开→收起过渡期间误判
  if (libraryDrag.value) return DASHBOARD_LIBRARY_PEEK_HEIGHT;
  const sheet = document.querySelector('[data-dashboard-library-sheet]');
  if (!sheet) return 0;
  const rect = sheet.getBoundingClientRect();
  if (rect.width <= 0 || rect.height <= 0) return 0;
  return Math.max(0, containerRect.bottom - rect.top);
}

function preventTouchScroll(event) {
  if (event.cancelable) event.preventDefault();
}

function addTouchPrevent() {
  if (touchPreventAttached) return;
  window.addEventListener('touchmove', preventTouchScroll, { passive: false });
  touchPreventAttached = true;
}

function removeTouchPrevent() {
  if (!touchPreventAttached) return;
  window.removeEventListener('touchmove', preventTouchScroll);
  touchPreventAttached = false;
}

function detachDragWindow() {
  if (!dragWindow) return;
  window.removeEventListener('pointermove', dragWindow.move);
  window.removeEventListener('pointerup', dragWindow.up);
  window.removeEventListener('pointercancel', dragWindow.up);
  dragWindow = null;
}

function attachDragWindow(onMove, onUp) {
  detachDragWindow();
  const move = event => onMove(event);
  const up = event => onUp(event);
  window.addEventListener('pointermove', move, { passive: false });
  window.addEventListener('pointerup', up);
  window.addEventListener('pointercancel', up);
  dragWindow = { move, up };
}

function isDraggingAny() {
  return !!cardDrag.value || !!libraryDrag.value;
}

function stepAutoScroll(timestamp) {
  autoScrollRaf = 0;
  if (!isDraggingAny()) return;
  const dt = Math.min(40, Math.max(0, timestamp - autoScrollLastTs));
  autoScrollLastTs = timestamp;
  const container = scrollContainer || resolveScrollContainer();
  if (container) {
    const rect = container.getBoundingClientRect();
    const bottomInset = getSheetBottomInset(rect);
    const speed = computeAutoScrollVelocity({
      y: latestPointer.y,
      top: rect.top,
      bottom: rect.bottom,
      edge: 96,
      bottomInset,
      maxSpeed: 28
    });
    if (Math.abs(speed) > 0.01) {
      const before = container.scrollTop;
      container.scrollTop = before + speed * (dt / 16.667);
      if (container.scrollTop !== before) refreshDragPreview();
    }
  }
  autoScrollRaf = requestAnimationFrame(stepAutoScroll);
}

function startAutoScroll() {
  if (autoScrollRaf) return;
  autoScrollLastTs = performance.now();
  autoScrollRaf = requestAnimationFrame(stepAutoScroll);
}

function stopAutoScroll() {
  if (autoScrollRaf) cancelAnimationFrame(autoScrollRaf);
  autoScrollRaf = 0;
}

function isPointerOverGridArea(x, y) {
  const container = scrollContainer || resolveScrollContainer();
  if (!container) return false;
  const rect = container.getBoundingClientRect();
  if (x < rect.left || x > rect.right || y < rect.top || y > rect.bottom) return false;
  if (libraryDrag.value) {
    // 长按拖拽时面板已收起，使用收起后的顶部位置作为投放区域下界
    const peekTop = window.innerHeight - 12 - DASHBOARD_LIBRARY_PEEK_HEIGHT;
    if (y >= peekTop - 2) return false;
    return true;
  }
  const sheet = document.querySelector('[data-dashboard-library-sheet]');
  if (sheet) {
    const sheetRect = sheet.getBoundingClientRect();
    if (sheetRect.height > 0 && y >= sheetRect.top - 2) return false;
  }
  return true;
}

function isPointerOverHeaderZone(x, y) {
  const el = heroWrapRef.value;
  if (!el) return false;
  const rect = el.getBoundingClientRect();
  const container = scrollContainer || resolveScrollContainer();
  const containerRect = container?.getBoundingClientRect();
  const top = containerRect ? Math.max(rect.top, containerRect.top - 16) : rect.top;
  const bottom = containerRect ? Math.min(rect.bottom, containerRect.bottom) : rect.bottom;
  return x >= rect.left - 12 && x <= rect.right + 12 && y >= top && y <= bottom;
}

function resolveInsertionIndex(x, y, visibleIds, draggedId) {
  const grid = gridRef.value;
  if (!grid) return 0;
  if (draggedId) {
    const placeholder = grid.querySelector(`[data-card-id="${draggedId}"]`);
    if (placeholder) {
      const rect = placeholder.getBoundingClientRect();
      if (x >= rect.left && x <= rect.right && y >= rect.top && y <= rect.bottom) {
        return null;
      }
    }
  }
  if (!visibleIds.length) return 0;
  const rects = [];
  for (const id of visibleIds) {
    const el = grid.querySelector(`[data-card-id="${id}"]`);
    if (!el) continue;
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) continue;
    rects.push({ id, rect });
  }
  if (!rects.length) return visibleIds.length;

  const direct = rects.find(({ rect }) => x >= rect.left && x <= rect.right && y >= rect.top && y <= rect.bottom);
  if (direct) {
    const idx = visibleIds.indexOf(direct.id);
    if (idx < 0) return null;
    return y < direct.rect.top + direct.rect.height / 2 ? idx : idx + 1;
  }

  const maxBottom = Math.max(...rects.map(item => item.rect.bottom));
  const minTop = Math.min(...rects.map(item => item.rect.top));
  if (y > maxBottom) return visibleIds.length;
  if (y < minTop) return 0;

  let nearest = rects[0];
  let bestDistance = Infinity;
  for (const item of rects) {
    const cx = item.rect.left + item.rect.width / 2;
    const cy = item.rect.top + item.rect.height / 2;
    const distance = Math.hypot(cx - x, cy - y);
    if (distance < bestDistance) {
      bestDistance = distance;
      nearest = item;
    }
  }
  const idx = visibleIds.indexOf(nearest.id);
  if (idx < 0) return null;
  return y < nearest.rect.top + nearest.rect.height / 2 ? idx : idx + 1;
}

function updateCardDragPreview() {
  if (!cardDrag.value) return;
  const draggedId = cardDrag.value.id;
  const hidden = draftHidden.value;
  const visibleWithout = draftOrder.value.filter(id => id !== draggedId && !hidden.has(id));
  const targetIndex = resolveInsertionIndex(latestPointer.x, latestPointer.y, visibleWithout, draggedId);
  if (targetIndex === null || targetIndex === undefined) return;
  const visibleNow = draftOrder.value.filter(id => !hidden.has(id));
  const currentIndex = visibleNow.indexOf(draggedId);
  if (currentIndex < 0 || targetIndex === currentIndex) return;
  const stamp = performance.now();
  if (stamp - lastReorderAt < 55) return;
  lastReorderAt = stamp;
  applyGridMutation(() => {
    setDraftOrder(moveToVisibleIndex(draftOrder.value, draggedId, visibleWithout, targetIndex));
  });
}

function updateLibraryCardPreview() {
  if (!libraryDrag.value || libraryDrag.value.item.type !== 'card') return;
  const id = libraryDrag.value.item.id;
  const x = latestPointer.x;
  const y = latestPointer.y;
  if (!isPointerOverGridArea(x, y)) return;
  const hidden = draftHidden.value;
  const visibleWithout = draftOrder.value.filter(cid => cid !== id && !hidden.has(cid));
  const targetIndex = resolveInsertionIndex(x, y, visibleWithout, id);

  if (!libraryCardInGrid.value) {
    const insertIndex = targetIndex === null || targetIndex === undefined ? visibleWithout.length : targetIndex;
    libraryCardInGrid.value = true;
    applyGridMutation(() => {
      showDraftItem(id);
      setDraftOrder(moveToVisibleIndex(draftOrder.value, id, visibleWithout, insertIndex));
    });
    return;
  }

  if (targetIndex === null || targetIndex === undefined) return;
  const visibleNow = draftOrder.value.filter(cid => !hidden.has(cid));
  const currentIndex = visibleNow.indexOf(id);
  if (currentIndex < 0 || targetIndex === currentIndex) return;
  const stamp = performance.now();
  if (stamp - lastReorderAt < 55) return;
  lastReorderAt = stamp;
  applyGridMutation(() => {
    setDraftOrder(moveToVisibleIndex(draftOrder.value, id, visibleWithout, targetIndex));
  });
}

function updateLibraryHeaderHover() {
  if (!libraryDrag.value || libraryDrag.value.item.type !== 'header') return;
  libraryHeaderHover.value = isPointerOverHeaderZone(latestPointer.x, latestPointer.y);
}

function refreshDragPreview() {
  if (cardDrag.value) {
    updateCardDragPreview();
  } else if (libraryDrag.value) {
    if (libraryDrag.value.item.type === 'card') updateLibraryCardPreview();
    else updateLibraryHeaderHover();
  }
}

function beginCardDrag(cardId, pointerId, x, y) {
  if (!cardGesture || cardGesture.mode === 'dragging') return;
  const el = gridRef.value?.querySelector(`[data-card-id="${cardId}"]`);
  if (!el) {
    cancelCardGesture();
    return;
  }
  const rect = el.getBoundingClientRect();
  if (cardGesture.holdTimer) {
    window.clearTimeout(cardGesture.holdTimer);
    cardGesture.holdTimer = 0;
  }
  cardGesture.mode = 'dragging';
  cardDrag.value = {
    id: cardId,
    pointerId,
    offsetX: x - rect.left,
    offsetY: y - rect.top,
    width: rect.width,
    height: rect.height,
    pointerX: x,
    pointerY: y,
    lastX: x,
    rotation: 0
  };
  draggingCardId.value = cardId;
  latestPointer.x = x;
  latestPointer.y = y;
  addTouchPrevent();
  startAutoScroll();
}

function cancelCardGesture() {
  if (cardGesture) {
    if (cardGesture.holdTimer) window.clearTimeout(cardGesture.holdTimer);
    cardGesture = null;
  }
  detachDragWindow();
  if (cardDrag.value) {
    cardDrag.value = null;
    draggingCardId.value = '';
  }
  removeTouchPrevent();
  if (!libraryDrag.value) stopAutoScroll();
}

function onCardPointerDown(cardId, event) {
  if (!isCustomizing.value || coverEditorOpen.value) return;
  if (libraryDrag.value || cardDrag.value || cardGesture) return;
  if (event.pointerType === 'mouse' && event.button !== 0) return;
  const target = event.target;
  if (target && typeof target.closest === 'function' && target.closest('button')) return;

  cardGesture = {
    cardId,
    pointerId: event.pointerId,
    pointerType: event.pointerType || 'mouse',
    startX: event.clientX,
    startY: event.clientY,
    lastX: event.clientX,
    lastY: event.clientY,
    mode: 'pending',
    holdTimer: 0
  };

  if (cardGesture.pointerType !== 'mouse') {
    cardGesture.holdTimer = window.setTimeout(() => {
      if (!cardGesture || cardGesture.mode !== 'pending') return;
      cardGesture.holdTimer = 0;
      beginCardDrag(cardGesture.cardId, cardGesture.pointerId, cardGesture.lastX, cardGesture.lastY);
    }, 180);
  }

  attachDragWindow(onCardGestureMove, onCardGestureEnd);
}

function onCardGestureMove(event) {
  if (!cardGesture || event.pointerId !== cardGesture.pointerId) return;
  cardGesture.lastX = event.clientX;
  cardGesture.lastY = event.clientY;

  if (cardGesture.mode === 'pending') {
    const distance = Math.hypot(event.clientX - cardGesture.startX, event.clientY - cardGesture.startY);
    if (cardGesture.pointerType === 'mouse') {
      if (distance > 4) beginCardDrag(cardGesture.cardId, cardGesture.pointerId, event.clientX, event.clientY);
    } else if (distance > 8) {
      cancelCardGesture();
    }
    return;
  }

  if (cardGesture.mode === 'dragging' && cardDrag.value) {
    if (event.cancelable) event.preventDefault();
    const dx = event.clientX - cardDrag.value.lastX;
    cardDrag.value.pointerX = event.clientX;
    cardDrag.value.pointerY = event.clientY;
    cardDrag.value.rotation = Math.max(-5, Math.min(5, dx * 0.55));
    cardDrag.value.lastX = event.clientX;
    latestPointer.x = event.clientX;
    latestPointer.y = event.clientY;
    updateCardDragPreview();
  }
}

function onCardGestureEnd(event) {
  if (!cardGesture || event.pointerId !== cardGesture.pointerId) return;
  cancelCardGesture();
}

function startLibraryDrag(item, info) {
  if (!isCustomizing.value || coverEditorOpen.value || !item || !info?.rect) return;
  cancelCardGesture();
  const pointer = { x: info.clientX, y: info.clientY };
  latestPointer.x = pointer.x;
  latestPointer.y = pointer.y;
  libraryDrag.value = {
    item,
    pointerId: info.pointerId,
    offsetX: pointer.x - info.rect.left,
    offsetY: pointer.y - info.rect.top,
    width: info.rect.width,
    height: info.rect.height,
    pointerX: pointer.x,
    pointerY: pointer.y,
    lastX: pointer.x,
    rotation: 0
  };
  libraryCardInGrid.value = false;
  libraryHeaderHover.value = false;
  addTouchPrevent();
  attachDragWindow(onLibraryDragMove, onLibraryDragEnd);
  startAutoScroll();
  if (item.type === 'card') updateLibraryCardPreview();
  else updateLibraryHeaderHover();
}

function onLibraryDragMove(event) {
  if (!libraryDrag.value || event.pointerId !== libraryDrag.value.pointerId) return;
  if (event.cancelable) event.preventDefault();
  const dx = event.clientX - libraryDrag.value.lastX;
  libraryDrag.value.pointerX = event.clientX;
  libraryDrag.value.pointerY = event.clientY;
  libraryDrag.value.rotation = Math.max(-5, Math.min(5, dx * 0.55));
  libraryDrag.value.lastX = event.clientX;
  latestPointer.x = event.clientX;
  latestPointer.y = event.clientY;
  if (libraryDrag.value.item.type === 'card') updateLibraryCardPreview();
  else updateLibraryHeaderHover();
}

function onLibraryDragEnd(event) {
  if (!libraryDrag.value || event.pointerId !== libraryDrag.value.pointerId) return;
  const active = libraryDrag.value;
  detachDragWindow();
  removeTouchPrevent();
  stopAutoScroll();
  if (active.item.type === 'header' && libraryHeaderHover.value) {
    applyGridMutation(() => showDraftItem(active.item.id));
  }
  libraryDrag.value = null;
  libraryCardInGrid.value = false;
  libraryHeaderHover.value = false;
}

function cancelLibraryDrag() {
  if (!libraryDrag.value) return;
  detachDragWindow();
  removeTouchPrevent();
  stopAutoScroll();
  libraryDrag.value = null;
  libraryCardInGrid.value = false;
  libraryHeaderHover.value = false;
}

function cancelActiveDrags() {
  cancelCardGesture();
  cancelLibraryDrag();
}

const removedItems = computed(() => (isCustomizing.value ? removedLibraryItems(draftHidden.value) : []));
const libraryDisplayItems = computed(() => {
  const items = removedItems.value;
  const active = libraryDrag.value;
  if (active && !items.some(item => item.key === active.item.key)) return [...items, active.item];
  return items;
});
const libraryDraggingKey = computed(() => libraryDrag.value?.item.key || '');
const showLibrarySheet = computed(() =>
  isCustomizing.value && !coverEditorOpen.value && (removedItems.value.length > 0 || !!libraryDrag.value)
);

function isCardPlaceholder(cardId) {
  if (draggingCardId.value === cardId) return true;
  return !!(
    libraryDrag.value &&
    libraryDrag.value.item.type === 'card' &&
    libraryDrag.value.item.id === cardId &&
    libraryCardInGrid.value
  );
}

const dragOverlay = computed(() => {
  if (cardDrag.value) {
    const drag = cardDrag.value;
    return {
      item: { type: 'card', id: drag.id, key: drag.id },
      width: drag.width,
      left: drag.pointerX - drag.offsetX,
      top: drag.pointerY - drag.offsetY,
      rotation: drag.rotation,
      scale: 1.045
    };
  }
  if (libraryDrag.value) {
    const drag = libraryDrag.value;
    return {
      item: drag.item,
      width: drag.width,
      left: drag.pointerX - drag.offsetX,
      top: drag.pointerY - drag.offsetY,
      rotation: drag.rotation,
      scale: 1.045
    };
  }
  return null;
});

const dragOverlayStyle = computed(() => {
  const overlay = dragOverlay.value;
  if (!overlay) return undefined;
  return {
    position: 'fixed',
    zIndex: 92,
    left: `${Math.round(overlay.left)}px`,
    top: `${Math.round(overlay.top)}px`,
    width: `${Math.round(overlay.width)}px`,
    pointerEvents: 'none',
    transform: `rotate(${overlay.rotation.toFixed(2)}deg) scale(${overlay.scale})`,
    transformOrigin: 'center center'
  };
});

/* ---------------- 顶部高度调节 ---------------- */
function onHeaderResizeStart() {}
function onHeaderResizeDelta(deltaPx) {
  if (!isCustomizing.value) return;
  const next = clampExtraHeight(draftExtra.value + Number(deltaPx || 0), maxExtra.value);
  if (next !== draftExtra.value) draftExtra.value = next;
}
function onHeaderResizeEnd() {}

function onNavigate(target) {
  if (isCustomizing.value || coverEditorOpen.value) return;
  emit('navigate', target);
}

/* ---------------- 生命周期 ---------------- */
onMounted(() => {
  viewportHeight.value = window.innerHeight;
  resolveScrollContainer();
  document.addEventListener('keydown', onDocKeydown);
  document.addEventListener('pointerdown', onDocPointerDown);
  window.addEventListener('resize', onWindowResize);
  scrollContainer?.addEventListener('scroll', onContainerScroll, { passive: true });

  if (coverDataUrl.value && !coverSeed.value) {
    const source = coverDataUrl.value;
    computeSeedFromDataUrl(source).then(seed => {
      if (seed && coverDataUrl.value === source && !coverSeed.value) setCoverSeed(seed);
    });
  }
});

onBeforeUnmount(() => {
  if (editorOwnsMediaUrl && editorMediaUrl.value) {
    try { URL.revokeObjectURL(editorMediaUrl.value); } catch { /* ignore */ }
  }
  clearInterval(clock);
  cancelActiveDrags();
  clearRemoveTimers();
  removeTouchPrevent();
  stopAutoScroll();
  detachDragWindow();
  document.removeEventListener('keydown', onDocKeydown);
  document.removeEventListener('pointerdown', onDocPointerDown);
  window.removeEventListener('resize', onWindowResize);
  scrollContainer?.removeEventListener('scroll', onContainerScroll);
});
</script>

<style scoped>
.dashboard-hero-drop {
  outline: 3px solid var(--md-sys-color-primary);
  outline-offset: 4px;
}

.dashboard-menu {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 210px;
  padding: 6px;
  border-radius: var(--md-sys-shape-corner-extra-large);
  border: 1px solid color-mix(in srgb, var(--md-sys-color-on-surface) 12%, transparent);
  background: color-mix(in srgb, var(--md-sys-color-surface-container-high) 90%, transparent);
  color: var(--md-sys-color-on-surface);
  box-shadow: var(--md-sys-elevation-level3), inset 0 1px 0 color-mix(in srgb, white 28%, transparent);
  -webkit-backdrop-filter: blur(22px) saturate(1.4);
  backdrop-filter: blur(22px) saturate(1.4);
}

.dashboard-menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-height: 44px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--md-sys-shape-corner-large);
  background: transparent;
  color: var(--md-sys-color-on-surface);
  font-size: 13.5px;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition: background-color 150ms var(--md-sys-motion-easing-emphasized);
}

button.dashboard-menu-item:hover {
  background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent);
}

.dashboard-menu-toggle {
  cursor: default;
}

.dashboard-menu-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  border-radius: var(--md-sys-shape-corner-full);
  background: var(--md-sys-color-primary-container);
  color: var(--md-sys-color-on-primary-container);
}

.dashboard-drag-overlay-inner {
  border-radius: var(--app-shape-bento);
  overflow: hidden;
  background: var(--md-sys-color-surface-container);
  box-shadow:
    var(--md-sys-elevation-level4),
    0 0 0 2px color-mix(in srgb, var(--md-sys-color-primary) 70%, transparent);
  will-change: transform;
}

@media (prefers-reduced-transparency: reduce) {
  .dashboard-menu {
    -webkit-backdrop-filter: none;
    backdrop-filter: none;
    background: var(--md-sys-color-surface-container-high);
  }
}
</style>
