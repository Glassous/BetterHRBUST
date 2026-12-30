<template>
  <section
    ref="sectionRef"
    class="relative overflow-hidden rounded-[var(--md-sys-shape-corner-extra-large-increased)]"
    :style="{ backgroundColor: sectionBackground }"
  >
    <!-- 封面图铺满整个头部（含课程预告区域），与 Android DashboardScenicHeader 一致 -->
    <video
      v-if="isVideoCover"
      ref="coverVideoRef"
      :key="coverMediaSrc"
      :src="coverMediaSrc"
      :poster="coverImage"
      :loop="coverPlayback === 'loop'"
      autoplay
      muted
      playsinline
      aria-hidden="true"
      class="pointer-events-none absolute inset-0 h-full w-full object-cover"
      :style="coverStyle"
    />
    <img
      v-else-if="coverImage"
      :src="isAnimatedCover ? coverMediaSrc : coverImage"
      alt=""
      aria-hidden="true"
      class="pointer-events-none absolute inset-0 h-full w-full object-cover"
      :style="coverStyle"
      draggable="false"
    />
    <div
      v-if="(coverImage || isVideoCover) && !usePageBackground"
      class="pointer-events-none absolute inset-0 bg-gradient-to-b from-black/35 via-transparent to-black/55"
      aria-hidden="true"
    />

    <!-- 上部：动态风景画（或自定义封面）+ 问候 / 节日 / 日期周次 / 同步状态 -->
    <div ref="heroRef" class="relative w-full" :class="heroMinHeightClass" :style="heroExtraStyle">
      <canvas v-show="!coverImage" ref="canvasRef" class="absolute inset-0 h-full w-full" aria-hidden="true" />

      <div
        class="relative z-10 flex flex-wrap items-start justify-between gap-3.5 px-6 pt-5"
        :class="heroPaddingClass"
      >
        <div v-if="showGreeting" class="relative min-w-0 flex-1 basis-[220px]">
          <div class="space-y-1">
            <template v-if="festival">
              <p class="text-[13.5px] font-semibold leading-snug text-white/[0.86]">
                {{ festival.subtitle }}
              </p>
              <h2 class="text-[30px] font-bold leading-tight tracking-[-0.02em] text-white sm:text-[34px]">
                {{ festival.title }}
              </h2>
            </template>
            <template v-else>
              <p class="text-[13.5px] font-semibold text-white/[0.86]">{{ greeting }}</p>
              <h2 class="text-[30px] font-bold leading-tight tracking-[-0.02em] text-white sm:text-[34px]">
                {{ t('tab.dashboard') }}
              </h2>
            </template>

            <div class="flex flex-wrap items-center gap-2.5 pt-1.5">
              <span class="text-[13.5px] font-semibold text-white/[0.86] num-tabular">
                {{ dateText }}
              </span>
              <span class="inline-flex items-center gap-1.5 rounded-full bg-white/[0.16] px-3 py-1 text-[12px] font-semibold text-white">
                <Icon name="calendar" customClass="h-3.5 w-3.5" />
                {{ weekText }}
              </span>
            </div>
          </div>

          <template v-if="editable">
            <div
              class="pointer-events-none absolute -inset-2 rounded-[var(--md-sys-shape-corner-large)] border-2 border-dashed border-white/70 bg-white/[0.06]"
              aria-hidden="true"
            />
            <button
              type="button"
              class="absolute -right-3 -top-3 z-20 inline-flex h-7 w-7 cursor-pointer items-center justify-center rounded-full border border-[var(--md-sys-color-outline-variant)] bg-[var(--md-sys-color-error-container)] text-[var(--md-sys-color-on-error-container)] shadow-[var(--md-sys-elevation-level2)] transition-transform active:scale-90"
              :aria-label="t('scenic.removeGreetingAria')"
              :title="t('scenic.removeGreetingAria')"
              @pointerdown.stop
              @click.stop="$emit('remove-greeting')"
            >
              <Icon name="x" customClass="h-3.5 w-3.5" />
            </button>
          </template>
        </div>

        <div v-if="!editable" class="ml-auto flex shrink-0 flex-wrap items-center gap-2">
          <template v-if="isLoggedIn">
            <button
              type="button"
              class="inline-flex cursor-pointer items-center gap-2 rounded-full bg-[#0C182B]/[0.46] px-3 py-1.5 text-white transition-colors hover:bg-[#0C182B]/[0.62] disabled:cursor-wait disabled:opacity-80"
              :aria-label="syncing ? t('scenic.syncingAria') : t('scenic.refreshAria')"
              :disabled="syncing"
              @click="handleRefresh"
            >
              <span class="h-[7px] w-[7px] shrink-0 rounded-full" :style="{ backgroundColor: syncDotColor }" />
              <span class="max-w-[190px] truncate text-[12px] font-medium text-white/[0.92] num-tabular">
                {{ syncCaption }}
              </span>
              <Icon name="refresh" customClass="h-3.5 w-3.5 shrink-0 text-white/[0.88]" />
            </button>
          </template>
          <template v-else>
            <span v-if="hasCachedData" class="text-[11.5px] font-medium text-white/[0.68] num-tabular">
              {{ t('scenic.offlineCache', { time: lastSyncText }) }}
            </span>
            <button
              type="button"
              class="inline-flex cursor-pointer items-center gap-1.5 rounded-full bg-white px-3.5 py-1.5 text-[12px] font-bold text-[#0C182B] transition-transform active:scale-[0.97]"
              @click="handleNavigate('login')"
            >
              <Icon name="key" customClass="h-3.5 w-3.5" />
              {{ t('scenic.loginPortal') }}
            </button>
          </template>
          <slot name="hero-actions" />
        </div>
      </div>
    </div>

    <!-- 下部：今日 / 明日 / 下周课程焦点（有封面时叠加与 Android CourseGlass 一致的毛玻璃） -->
    <div v-if="showCourses" class="relative">
      <div
        v-if="coverImage"
        class="dashboard-course-glass pointer-events-none absolute inset-0"
        :style="courseGlassStyle"
        aria-hidden="true"
      />
      <button
        v-if="plan && first"
        type="button"
        class="relative z-10 w-full cursor-pointer px-6 pb-6 pt-2 text-left text-white transition-colors duration-200 hover:bg-white/[0.05] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-white/70"
        :class="editable ? 'pointer-events-none' : ''"
        :aria-disabled="editable ? 'true' : undefined"
        :aria-label="t('scenic.courseFocusAria')"
        @click="handleNavigate('timetable')"
      >
      <div class="space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex min-w-0 flex-wrap items-center gap-2">
            <span class="h-2 w-2 shrink-0 rounded-full" :style="{ backgroundColor: courseAccent }" />
            <span class="text-[13px] font-bold text-white">{{ plan.headerPrefix }}</span>
            <span
              v-if="firstSlot"
              class="inline-flex items-center gap-1 rounded-full bg-white/[0.13] px-2.5 py-0.5 text-[12px] font-semibold text-white num-tabular"
            >
              <Icon name="clock" customClass="h-3.5 w-3.5 opacity-80" />
              {{ firstSlot }}
            </span>
            <span
              v-if="courseTag"
              class="rounded-full bg-white/[0.18] px-2 py-0.5 text-[11px] font-semibold text-white"
            >
              {{ courseTag }}
            </span>
          </div>

          <div class="flex shrink-0 items-center gap-2">
            <span class="text-[11.5px] font-medium text-white/[0.68]">{{ focusLabel }}</span>
            <span class="rounded-full bg-white/[0.15] px-3 py-1 text-[12px] font-semibold text-white num-tabular">
              {{ plan.pillLabel }}
            </span>
          </div>
        </div>

        <div class="flex items-center gap-2.5">
          <span class="h-[22px] w-[3.5px] shrink-0 rounded-full" :style="{ backgroundColor: courseAccent }" />
          <h3 class="min-w-0 flex-1 text-[22px] font-bold leading-tight tracking-tight text-white line-clamp-2 sm:text-[26px]">
            {{ first.courseName }}
          </h3>
          <Icon name="chevron-right" customClass="h-[18px] w-[18px] shrink-0 text-white/[0.86]" />
        </div>

        <div class="flex flex-wrap items-center gap-x-3.5 gap-y-1 text-[13px] text-white/[0.86]">
          <span v-if="first.location" class="inline-flex items-center gap-1.5 font-medium">
            <Icon name="map-pin" customClass="h-[15px] w-[15px] shrink-0" />
            {{ first.location }}
          </span>
          <span v-if="first.teacher" class="inline-flex items-center gap-1.5">
            <Icon name="profile" customClass="h-[15px] w-[15px] shrink-0" />
            {{ first.teacher }}
          </span>
          <span v-if="first.weeks" class="text-[12px] text-white/[0.68] num-tabular">
            {{ first.weeks }}
          </span>
        </div>

        <template v-if="displayCourses.length > 1">
          <div class="border-t border-white/[0.14] pt-2.5">
            <div class="space-y-1.5">
              <div
                v-for="(later, idx) in displayCourses.slice(1, 3)"
                :key="`${later.courseName}-${later.sectionIndex}-${idx}`"
                class="flex items-center justify-between gap-3 text-[13px]"
              >
                <div class="flex min-w-0 items-center gap-2.5">
                  <span class="w-[62px] shrink-0 text-[12px] font-semibold text-white/[0.86] num-tabular">
                    {{ laterSlot(later) }}
                  </span>
                  <span class="truncate font-medium text-white">{{ later.courseName }}</span>
                </div>
                <span v-if="later.location" class="shrink-0 truncate text-[12px] text-white/[0.68]">
                  {{ later.location }}
                </span>
              </div>
            </div>
            <p v-if="displayCourses.length > 3" class="pt-1.5 text-[12px] text-white/[0.68]">
              {{ t('scenic.moreCoursesHint', { n: displayCourses.length - 3 }) }}
            </p>
          </div>
        </template>
      </div>
    </button>

      <div
        v-else
        class="relative z-10 flex flex-wrap items-center justify-between gap-4 px-6 pb-6 pt-1.5"
        :class="editable ? 'pointer-events-none' : ''"
      >
        <div class="flex min-w-0 flex-1 items-center gap-3.5">
          <span class="relative inline-flex h-11 w-11 shrink-0 items-center justify-center">
            <UiOrganicShape name="clover" customClass="absolute inset-0 h-full w-full text-white/[0.14]" />
            <Icon name="calendar" customClass="relative z-10 h-5 w-5 text-white" />
          </span>
          <div class="min-w-0">
            <div class="flex flex-wrap items-center gap-2">
              <h3 class="text-[17px] font-bold text-white">{{ emptyTitle }}</h3>
              <span
                v-if="!isHolidayEgg"
                class="rounded-[var(--app-shape-badge)] bg-white/[0.14] px-2.5 py-0.5 text-[11px] font-medium text-white/[0.86]"
              >
                {{ t('dashboard.todayFocus') }}
              </span>
            </div>
            <p class="mt-1 text-[13px] leading-relaxed text-white/[0.86]">{{ emptySubtitle }}</p>
          </div>
        </div>

        <div class="flex shrink-0 items-center gap-2">
          <button type="button" :class="[scenicPillClass, 'bg-white/[0.12]']" @click="handleNavigate('classroom')">
            <Icon name="classroom" customClass="h-[15px] w-[15px]" />
            {{ t('scenic.studyRoomsBtn') }}
          </button>
          <button type="button" :class="[scenicPillClass, 'bg-white/[0.22]']" @click="handleNavigate('timetable')">
            <Icon name="timetable" customClass="h-[15px] w-[15px]" />
            {{ t('scenic.fullTimetableBtn') }}
          </button>
        </div>
      </div>

      <template v-if="editable">
        <div
          class="pointer-events-none absolute inset-2 rounded-[var(--md-sys-shape-corner-large)] border-2 border-dashed border-white/70 bg-white/[0.05]"
          aria-hidden="true"
        />
        <button
          type="button"
          class="absolute right-4 top-2 z-20 inline-flex h-7 w-7 cursor-pointer items-center justify-center rounded-full border border-[var(--md-sys-color-outline-variant)] bg-[var(--md-sys-color-error-container)] text-[var(--md-sys-color-on-error-container)] shadow-[var(--md-sys-elevation-level2)] transition-transform active:scale-90"
          :aria-label="t('scenic.removeCoursesAria')"
          :title="t('scenic.removeCoursesAria')"
          @pointerdown.stop
          @click.stop="$emit('remove-courses')"
        >
          <Icon name="x" customClass="h-3.5 w-3.5" />
        </button>
      </template>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import UiOrganicShape from '@/components/ui/UiOrganicShape.vue';
import { useTheme } from '@/composables/useTheme.js';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useManualRefresh } from '@/composables/useManualRefresh.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeekday, formatWeek } = useI18n();
import { cssColor } from '@/utils/scenic/color.js';
import { harbinCelestialAt, harbinParts } from '@/utils/scenic/astronomy.js';
import {
  applyVacation,
  buildDashboardSceneSpec,
  computeSceneColors
} from '@/utils/scenic/sceneSpec.js';
import { drawScenicLandscape } from '@/utils/scenic/landscape.js';
import { getCourseColor } from '@/utils/courseColors.js';
import { getCombineSlotTime } from '@/utils/periodTimes.js';
import { prefersReducedMotion } from '@/utils/motion.js';
import { coverImageStyle, FALLBACK_COURSE_GLASS_TINT, sampleCourseGlassColors } from '@/utils/dashboardCover.js';

import holidayWinterImg from '@/assets/holiday-winter.webp';
import holidaySummerImg from '@/assets/holiday-summer.webp';
import holidayChristmasImg from '@/assets/holiday-christmas.webp';
import holidayChristmasEveImg from '@/assets/holiday-christmas-eve.webp';
import holidayNewYearImg from '@/assets/holiday-new-year.webp';
import holidayEasterImg from '@/assets/holiday-easter.webp';
import holidayHalloweenImg from '@/assets/holiday-halloween.webp';
import holidayChuxiImg from '@/assets/holiday-chuxi.webp';
import holidaySpringFestivalImg from '@/assets/holiday-spring-festival.webp';
import holidayLanternFestivalImg from '@/assets/holiday-lantern-festival.webp';
import holidayDragonBoatImg from '@/assets/holiday-dragon-boat.webp';
import holidayMidAutumnImg from '@/assets/holiday-mid-autumn.webp';
import holidayThanksgivingImg from '@/assets/holiday-thanksgiving.webp';
import holidaySetsubunImg from '@/assets/holiday-setsubun.webp';
import holidayYiPengImg from '@/assets/holiday-yi-peng.webp';

const props = defineProps({
  now: {
    type: Date,
    required: true
  },
  festival: {
    type: Object,
    default: null
  },
  vacationTheme: {
    type: String,
    default: ''
  },
  plan: {
    type: Object,
    default: null
  },
  isHoliday: {
    type: Boolean,
    default: false
  },
  semesterFinished: {
    type: Boolean,
    default: false
  },
  isHolidayEgg: {
    type: Boolean,
    default: false
  },
  editable: {
    type: Boolean,
    default: false
  },
  showGreeting: {
    type: Boolean,
    default: true
  },
  showCourses: {
    type: Boolean,
    default: true
  },
  extraHeight: {
    type: Number,
    default: 0
  },
  coverImage: {
    type: String,
    default: ''
  },
  coverCrop: {
    type: Object,
    default: null
  },
  coverKind: {
    type: String,
    default: 'static'
  },
  coverPlayback: {
    type: String,
    default: 'loop'
  },
  coverMediaSrc: {
    type: String,
    default: ''
  },
  coverTransparent: {
    type: Boolean,
    default: false
  }
});

const emit = defineEmits(['navigate', 'remove-greeting', 'remove-courses']);

const FESTIVAL_IMAGES = {
  new_year: holidayNewYearImg,
  chuxi: holidayChuxiImg,
  spring_festival: holidaySpringFestivalImg,
  lantern_festival: holidayLanternFestivalImg,
  easter: holidayEasterImg,
  dragon_boat: holidayDragonBoatImg,
  mid_autumn: holidayMidAutumnImg,
  halloween: holidayHalloweenImg,
  yi_peng: holidayYiPengImg,
  thanksgiving: holidayThanksgivingImg,
  setsubun: holidaySetsubunImg,
  christmas_eve: holidayChristmasEveImg,
  christmas: holidayChristmasImg
};

const { isDark } = useTheme();
const { isLoggedIn, offlineMode, userProfile, currentWeek } = useSession();
const { hasCachedData } = useAcademicData();
const { syncing, lastSyncText, refresh } = useManualRefresh();

const displayCourses = computed(() => props.plan?.courses || []);
const first = computed(() => displayCourses.value[0] || null);

const greeting = computed(() => {
  const hour = props.now.getHours();
  let text;
  if (hour < 6) text = t('dashboard.greetingNight');
  else if (hour < 11) text = t('dashboard.greetingMorning');
  else if (hour < 14) text = t('dashboard.greetingNoon');
  else if (hour < 18) text = t('dashboard.greetingAfternoon');
  else text = t('dashboard.greetingEvening');
  const name = String(userProfile.realName || '').trim();
  return name ? t('dashboard.greetingWithName', { base: text, name }) : text;
});

const dateText = computed(() => {
  const date = props.now;
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  return `${mm}-${dd}  ${formatWeekday(date.getDay() || 7)}`;
});

const weekText = computed(() => (props.isHoliday ? t('week.holiday') : formatWeek(currentWeek.value)));

const syncDotColor = computed(() => {
  if (syncing.value) return '#93C5FD';
  if (offlineMode.value) return '#FCD34D';
  return '#6EE7B7';
});

const syncCaption = computed(() =>
  syncing.value ? t('scenic.syncingAria') : t('dashboard.lastSync', { time: lastSyncText.value })
);

function slotTextOf(course) {
  if (!course) return '';
  if (course.customTimeText) return course.customTimeText;
  if (course.customStartTime && course.customEndTime) {
    return `${course.customStartTime} - ${course.customEndTime}`;
  }
  return getCombineSlotTime(course.sectionIndex) || course.sectionLabel || '';
}

const firstSlot = computed(() => slotTextOf(first.value));

const courseTag = computed(() => {
  const course = first.value;
  if (!course) return '';
  if (course.isExam) return t('classroom.legendExam');
  if (course.isCustomCourse || course.category === 'lab' || course.category === 'custom') {
    return course.category === 'custom' ? t('scenic.tagCustom') : t('scenic.tagLab');
  }
  if (course.isRescheduled) return t('timetable.moveCourse');
  return '';
});

const focusLabel = computed(() => {
  if (!props.plan) return '';
  if (props.plan.isToday) return t('dashboard.todayFocus');
  if (props.plan.isTomorrow) return t('scenic.tomorrowFocus');
  return t('scenic.upcomingFocus');
});

const courseAccent = computed(() => {
  const hue = first.value ? getCourseColor(first.value).hue : 220;
  return `hsl(${hue} 70% 64%)`;
});

const emptyTitle = computed(() => {
  if (props.isHolidayEgg || props.isHoliday || props.semesterFinished) return t('dashboard.happyHoliday');
  return t('dashboard.noMoreToday');
});

const emptySubtitle = computed(() => {
  if (props.isHolidayEgg) {
    return props.vacationTheme === 'winter' ? t('timetable.enjoyWinter') : t('timetable.enjoySummer');
  }
  if (props.isHoliday) return t('scenic.holidayHint');
  if (props.semesterFinished) return t('scenic.semesterFinishedHint');
  return t('scenic.doneTodayHint');
});

const scenicPillClass = 'inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-white/[0.28] px-3.5 py-1.5 text-[12px] font-bold text-white transition-colors hover:bg-white/[0.24] active:scale-[0.97]';

const heroMinHeightClass = computed(() =>
  props.festival || props.vacationTheme
    ? 'min-h-[348px] sm:min-h-[360px]'
    : 'min-h-[320px] sm:min-h-[340px]'
);

const heroPaddingClass = computed(() =>
  props.festival || props.vacationTheme ? 'pb-[168px]' : 'pb-[148px]'
);

const isWideHero = ref(typeof window !== 'undefined' && window.innerWidth >= 640);
let heroMediaQuery = null;

function syncHeroMedia() {
  if (heroMediaQuery) {
    isWideHero.value = heroMediaQuery.matches;
  } else if (typeof window !== 'undefined') {
    isWideHero.value = window.innerWidth >= 640;
  }
}

const heroExtraStyle = computed(() => {
  const extra = Number(props.extraHeight);
  if (!Number.isFinite(extra) || extra <= 0) return undefined;
  const base = props.festival || props.vacationTheme
    ? (isWideHero.value ? 360 : 348)
    : (isWideHero.value ? 340 : 320);
  return { minHeight: `${base + extra}px` };
});

const coverStyle = computed(() => coverImageStyle(props.coverCrop));
const isVideoCover = computed(() => props.coverKind === 'video' && !!props.coverMediaSrc);
const isAnimatedCover = computed(() => props.coverKind === 'animated' && !!props.coverMediaSrc);
const hasCustomCover = computed(() => !!props.coverImage || isVideoCover.value);
const usePageBackground = computed(() => hasCustomCover.value && (props.coverTransparent || props.coverKind === 'animated'));
const sectionBackground = computed(() => (usePageBackground.value ? 'var(--md-sys-color-surface)' : inkBackground.value));
const coverVideoRef = ref(null);
let coverVideoObserver = null;
let coverVideoVisible = true;

function syncCoverVideo() {
  const video = coverVideoRef.value;
  if (!video) return;
  const shouldPlay = !document.hidden && coverVideoVisible && !reducedMotion.value && !props.editable;
  if (shouldPlay) {
    const played = video.play?.();
    if (played && typeof played.catch === 'function') played.catch(() => {});
  } else {
    try { video.pause?.(); } catch { /* ignore */ }
  }
}

watch(
  [isVideoCover, () => props.coverPlayback, () => props.editable, () => props.coverMediaSrc],
  () => {
    const video = coverVideoRef.value;
    if (video && props.coverPlayback === 'loop' && video.ended) {
      try { video.currentTime = 0; } catch { /* ignore */ }
    }
    syncCoverVideo();
  },
  { flush: 'post' }
);

const sectionRef = ref(null);
const sectionSize = ref({ width: 0, height: 0 });
const courseGlassTint = ref(FALLBACK_COURSE_GLASS_TINT);
const courseGlassStyle = computed(() => ({ backgroundColor: courseGlassTint.value }));
let courseGlassToken = 0;

function updateSectionSize() {
  const el = sectionRef.value;
  if (!el) return;
  const width = Math.round(el.clientWidth || 0);
  const height = Math.round(el.clientHeight || 0);
  if (width > 0 && height > 0 && (sectionSize.value.width !== width || sectionSize.value.height !== height)) {
    sectionSize.value = { width, height };
  }
}

watch(
  [() => props.coverImage, () => props.coverCrop, () => sectionSize.value],
  async ([cover, crop, size]) => {
    const token = ++courseGlassToken;
    if (!cover) {
      courseGlassTint.value = FALLBACK_COURSE_GLASS_TINT;
      return;
    }
    const frameWidth = size.width || 640;
    const frameHeight = size.height || 480;
    const colors = await sampleCourseGlassColors(cover, crop, frameWidth, frameHeight);
    if (token !== courseGlassToken) return;
    courseGlassTint.value = colors?.tintCss || FALLBACK_COURSE_GLASS_TINT;
  },
  { immediate: true }
);

function handleNavigate(target) {
  if (props.editable) return;
  emit('navigate', target);
}

const reducedMotion = ref(prefersReducedMotion());
const sceneSpec = computed(() => {
  const parts = harbinParts(props.now);
  const sky = harbinCelestialAt(props.now);
  let spec = buildDashboardSceneSpec({
    parts,
    sky,
    festivalId: props.festival?.id || '',
    isDark: isDark.value,
    motionEnabled: !reducedMotion.value
  });
  if (props.vacationTheme) spec = applyVacation(spec, props.vacationTheme);
  return spec;
});
const ink = computed(() => computeSceneColors(sceneSpec.value));
const inkBackground = computed(() => cssColor(ink.value.base));

const canvasRef = ref(null);
const heroRef = ref(null);
const imageCache = new Map();
let ctx = null;
let resizeObserver = null;
let rafId = 0;
let running = false;
let lastFrameAt = 0;
let canvasWidth = 0;
let canvasHeight = 0;

const winterImage = loadScenicImage(holidayWinterImg);
const summerImage = loadScenicImage(holidaySummerImg);
const festivalImage = computed(() => {
  const id = props.festival?.id || '';
  const url = FESTIVAL_IMAGES[id];
  return url ? loadScenicImage(url) : null;
});

function loadScenicImage(url) {
  if (!url) return null;
  if (imageCache.has(url)) return imageCache.get(url);
  const image = new Image();
  image.decoding = 'async';
  image.addEventListener('load', () => {
    if (reducedMotion.value) drawStaticFrame();
  }, { once: true });
  image.src = url;
  imageCache.set(url, image);
  return image;
}

function currentImages() {
  return {
    festival: festivalImage.value,
    winter: winterImage,
    summer: summerImage
  };
}

function measureCanvas() {
  const hero = heroRef.value;
  if (!hero) return false;
  const width = Math.max(1, Math.round(hero.clientWidth));
  const height = Math.max(1, Math.round(hero.clientHeight));
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  const canvas = canvasRef.value;
  if (!canvas) return false;
  if (canvasWidth !== width || canvasHeight !== height) {
    canvasWidth = width;
    canvasHeight = height;
    canvas.width = Math.round(width * dpr);
    canvas.height = Math.round(height * dpr);
  }
  if (!ctx) ctx = canvas.getContext('2d');
  if (!ctx) return false;
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  return true;
}

function drawFrame(timestamp) {
  if (!measureCanvas()) return;
  const t = reducedMotion.value ? 0 : (timestamp / 1000) % 3600;
  drawScenicLandscape(ctx, canvasWidth, canvasHeight, sceneSpec.value, ink.value, t, currentImages());
}

function drawStaticFrame() {
  if (reducedMotion.value) drawFrame(0);
}

function animate(timestamp) {
  if (!running) return;
  if (timestamp - lastFrameAt >= 32) {
    lastFrameAt = timestamp;
    try {
      drawFrame(timestamp);
    } catch (error) {
      running = false;
      if (import.meta.env.DEV) console.error('[scenic] 绘制失败，已停止动画', error);
      return;
    }
  }
  rafId = requestAnimationFrame(animate);
}

function startAnimation() {
  if (props.coverImage) return;
  if (running || reducedMotion.value || document.hidden) return;
  running = true;
  lastFrameAt = 0;
  rafId = requestAnimationFrame(animate);
}

function stopAnimation() {
  running = false;
  if (rafId) {
    cancelAnimationFrame(rafId);
    rafId = 0;
  }
}

function handleRefresh() {
  return refresh();
}

function handleVisibilityChange() {
  if (document.hidden || props.coverImage) {
    stopAnimation();
  } else if (!reducedMotion.value) {
    startAnimation();
  }
  syncCoverVideo();
}

let motionQuery = null;
function handleMotionChange(event) {
  reducedMotion.value = event.matches;
  if (reducedMotion.value) {
    stopAnimation();
    drawStaticFrame();
  } else if (!props.coverImage) {
    startAnimation();
  }
  syncCoverVideo();
}

watch([sceneSpec, ink], () => {
  if (reducedMotion.value) drawStaticFrame();
});

watch(
  () => props.coverImage,
  hasCover => {
    if (hasCover) {
      stopAnimation();
    } else if (reducedMotion.value) {
      drawStaticFrame();
    } else {
      startAnimation();
    }
  }
);

onMounted(() => {
  if (typeof window !== 'undefined' && window.matchMedia) {
    heroMediaQuery = window.matchMedia('(min-width: 640px)');
    syncHeroMedia();
    heroMediaQuery.addEventListener?.('change', syncHeroMedia);
  }
  if (heroRef.value) {
    resizeObserver = new ResizeObserver(() => {
      updateSectionSize();
      if (props.coverImage) return;
      if (reducedMotion.value) drawStaticFrame();
      else startAnimation();
    });
    resizeObserver.observe(heroRef.value);
  }
  if (sectionRef.value) {
    updateSectionSize();
    if (typeof ResizeObserver !== 'undefined') {
      if (resizeObserver) {
        resizeObserver.observe(sectionRef.value);
      } else {
        resizeObserver = new ResizeObserver(() => updateSectionSize());
        resizeObserver.observe(sectionRef.value);
      }
    }
  }
  if (typeof window !== 'undefined' && window.matchMedia) {
    motionQuery = window.matchMedia('(prefers-reduced-motion: reduce)');
    motionQuery.addEventListener?.('change', handleMotionChange);
  }
  document.addEventListener('visibilitychange', handleVisibilityChange);
  if (sectionRef.value && typeof IntersectionObserver !== 'undefined') {
    coverVideoObserver = new IntersectionObserver(entries => {
      const entry = entries[0];
      coverVideoVisible = entry ? entry.isIntersecting : true;
      syncCoverVideo();
    }, { threshold: 0.01 });
    coverVideoObserver.observe(sectionRef.value);
  }
  syncCoverVideo();
  if (!props.coverImage) {
    if (reducedMotion.value) drawStaticFrame();
    else startAnimation();
  }
});

onUnmounted(() => {
  stopAnimation();
  resizeObserver?.disconnect();
  resizeObserver = null;
  coverVideoObserver?.disconnect();
  coverVideoObserver = null;
  heroMediaQuery?.removeEventListener?.('change', syncHeroMedia);
  motionQuery?.removeEventListener?.('change', handleMotionChange);
  document.removeEventListener('visibilitychange', handleVisibilityChange);
  ctx = null;
});

function laterSlot(course) {
  return slotTextOf(course);
}
</script>

<style scoped>
/* 对齐 Android CourseGlass：blur=6dp、60% 饱和提亮，顶部 56px 渐显，颜色由封面下缘主色派生 */
.dashboard-course-glass {
  -webkit-backdrop-filter: blur(6px) saturate(1.5);
  backdrop-filter: blur(6px) saturate(1.5);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.14);
  -webkit-mask-image: linear-gradient(
    to bottom,
    transparent 0,
    rgba(0, 0, 0, 0.16) 14px,
    rgba(0, 0, 0, 0.84) 42px,
    #000 56px
  );
  mask-image: linear-gradient(
    to bottom,
    transparent 0,
    rgba(0, 0, 0, 0.16) 14px,
    rgba(0, 0, 0, 0.84) 42px,
    #000 56px
  );
}

@media (prefers-reduced-transparency: reduce) {
  .dashboard-course-glass {
    -webkit-backdrop-filter: none;
    backdrop-filter: none;
  }
}
</style>
