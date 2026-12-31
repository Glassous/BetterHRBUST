<template>
  <!-- 已调出原位置占位卡（不参与 GSAP Flip，点击可查看去向或还原） -->
  <button
    v-if="course.isMovedOut"
    type="button"
    :class="[
      'tt-moved-out w-full h-full rounded-[var(--md-sys-shape-corner-large)] border border-dashed px-2.5 py-2 text-left transition-colors cursor-pointer flex flex-col justify-between gap-1',
      rescheduleMode
        ? 'border-[var(--md-sys-color-outline-variant)] bg-[var(--md-sys-color-surface-container)]/50 text-[var(--app-color-on-surface-muted)]'
        : 'border-[var(--md-sys-color-outline-variant)] bg-[var(--md-sys-color-surface-container)]/40 hover:bg-[var(--md-sys-color-surface-container-high)]/70 text-[var(--app-color-on-surface-muted)]'
    ]"
    @click.stop="onMovedOutClick"
  >
    <div class="flex items-center justify-between gap-1.5 min-w-0">
      <span class="inline-flex items-center px-1.5 py-0.5 rounded-full text-[10px] font-semibold bg-[var(--md-sys-color-surface-container-highest)] text-[var(--md-sys-color-on-surface-variant)] shrink-0">
        {{ t('ttCard.movedOut') }}
      </span>
      <span v-if="!rescheduleMode" class="text-[10px] text-[var(--md-sys-color-primary)] font-medium shrink-0">{{ t('ttCard.restoreOrEdit') }}</span>
    </div>
    <div class="text-xs font-medium text-[var(--md-sys-color-on-surface-variant)] line-clamp-1 line-through decoration-[var(--app-color-on-surface-muted)]/60">
      {{ course.courseName }}
    </div>
    <div class="text-[11px] text-[var(--app-color-on-surface-muted)] truncate">
      → {{ course.movedToLabel }}
    </div>
  </button>

  <!--
    课程卡片：小卡与大卡是**同一个** DOM 节点。
    展开时该节点被 Teleport 到 body（脱离课表网格的层叠/裁剪上下文）并切换为居中固定定位，
    由 GSAP Flip 在这个元素自身上完成 First → Last → Invert → Play，不存在两张卡片叠加。
  -->
  <template v-else>
  <Teleport to="body" :disabled="!(expanded || closing)">
    <div
      ref="cardRef"
      class="tt-card"
      :draggable="rescheduleMode && active && !expanded && !closing"
      :class="[
        !(expanded || closing) ? (active ? 'course-card' : COURSE_MUTED) : '',
        {
          'is-floating': expanded || closing,
          'is-open': expanded,
          'is-reschedule-selectable': rescheduleMode && active && !expanded,
          'is-reschedule-selected': rescheduleMode && selectedForReschedule && !expanded,
          'is-reschedule-disabled': rescheduleMode && !active && !expanded,
          'is-dragging': dragging
        }
      ]"
      :style="cardStyle"
      :role="expanded ? 'dialog' : 'button'"
      :tabindex="expanded ? undefined : 0"
      :aria-modal="expanded ? 'true' : null"
      :aria-label="expanded ? t('ttCard.detailsAria', { name: course.courseName }) : cardAriaLabel"
      @click.stop="onCardClick"
      @dragstart="onDragStart"
      @dragend="onDragEnd"
      @keydown.enter.prevent="!expanded && onCardClick()"
      @keydown.space.prevent="!expanded && onCardClick()"
      @keydown.esc.stop="requestClose"
    >
      <div
        :class="(expanded || closing) ? ['tt-hero', active ? 'course-card' : COURSE_MUTED] : null"
        :style="(expanded || closing) ? heroStyle : null"
      >
        <div
          v-if="expanded || closing"
          aria-hidden="true"
          class="pointer-events-none absolute -right-5 -top-5 w-[112px] h-[112px] opacity-14 select-none"
        >
          <UiOrganicShape name="soft-burst" class="w-full h-full" />
        </div>

        <div class="tt-top relative z-10">
          <div
            v-if="hasBadges"
            class="tt-badges flex flex-wrap items-center gap-1 mb-1.5"
          >
            <span v-if="course.isExam" class="tt-tag tt-tag--exam">{{ t('classroom.legendExam') }}</span>
            <span v-else-if="course.isCancelled" class="tt-tag">{{ t('ttCard.cancelled') }}</span>
            <span v-else-if="course.category === 'lab'" class="tt-tag tt-tag--lab">{{ t('scenic.tagLab') }}</span>
            <span v-else-if="course.category === 'custom'" class="tt-tag tt-tag--custom">{{ t('scenic.tagCustom') }}</span>
            <span v-if="course.isRescheduled" class="tt-tag tt-tag--resched">{{ t('timetable.moveCourse') }}</span>
            <span v-if="course.customTimeText" class="tt-tag tt-tag--time num-tabular">{{ course.customTimeText }}</span>
          </div>

          <div class="tt-head">
            <div ref="titleRef" class="tt-title" :class="{ 'line-clamp-2': !expanded }">
              {{ course.courseName }}
            </div>
            <!-- 右上角正圆形关闭按钮：36px 圆 / 18px 叉号 / content 色 10% 底（Android 同款） -->
            <button
              v-if="expanded || closing"
              ref="closeRef"
              type="button"
              class="tt-close"
              :aria-label="t('common.close')"
              @click.stop="requestClose"
            >
              <Icon name="x" customClass="h-[18px] w-[18px]" />
            </button>
          </div>
          <div ref="locationRef" class="tt-location">{{ course.location || t('exam.tbd') }}</div>
        </div>

        <div ref="teacherRef" class="tt-teacher relative z-10">
          {{ course.teacher || '—' }}<span v-if="!expanded && course.weeks" class="tt-weeks"> · {{ course.weeks }}</span>
        </div>
      </div>

      <!-- 明细：只有大卡才有，随展开淡入（正常背景卡片，无分割线） -->
      <div v-if="expanded || closing" ref="factsRef" class="tt-facts">
        <div class="tt-facts-card">
          <div v-for="row in rows" :key="row.label" class="tt-row">
            <span class="tt-row-label">{{ row.label }}</span>
            <span class="tt-row-value">{{ row.value }}</span>
          </div>
        </div>

        <div v-if="course.isCustomCourse || course.isRescheduled || course.isCancelled || (active && !course.isExam)" class="tt-actions">
          <template v-if="course.isCustomCourse">
            <button type="button" class="tt-action-btn" @click.stop="triggerAction('edit', course)">
              <Icon name="edit" customClass="w-3.5 h-3.5" />
              <span>{{ t('common.edit') }}</span>
            </button>
            <button type="button" class="tt-action-btn tt-action-btn--danger" @click.stop="triggerAction('delete', course)">
              <Icon name="trash" customClass="w-3.5 h-3.5" />
              <span>{{ t('common.delete') }}</span>
            </button>
          </template>
          <template v-else-if="course.isCancelled">
            <button type="button" class="tt-action-btn" @click.stop="triggerAction('restore-cancelled', course.cancelledId)">
              <Icon name="refresh" customClass="w-3.5 h-3.5" />
              <span>{{ t('timetable.restoreClass') }}</span>
            </button>
          </template>
          <template v-else-if="course.isRescheduled">
            <button type="button" class="tt-action-btn" @click.stop="triggerAction('reschedule', course)">
              <Icon name="swap" customClass="w-3.5 h-3.5" />
              <span>{{ t('ttCard.editMove') }}</span>
            </button>
            <button type="button" class="tt-action-btn" @click.stop="triggerAction('restore', course)">
              <Icon name="refresh" customClass="w-3.5 h-3.5" />
              <span>{{ t('ttCard.restoreOrigin') }}</span>
            </button>
          </template>
          <template v-else-if="active && !course.isExam">
            <button type="button" class="tt-action-btn" @click.stop="triggerAction('reschedule', course)">
              <Icon name="swap" customClass="w-3.5 h-3.5" />
              <span>{{ t('ttCard.moveThisWeek') }}</span>
            </button>
            <button type="button" class="tt-action-btn" @click.stop="triggerAction('hide-week', course)">
              <Icon name="eye-off" customClass="w-3.5 h-3.5" />
              <span>{{ t('ttCard.cancelThisWeek') }}</span>
            </button>
          </template>
        </div>
      </div>
    </div>
  </Teleport>

  <!-- 遮罩：独立 Teleport，退场动画期间仍需留在 body 内做淡出 -->
  <Teleport to="body">
    <div
      v-if="expanded || closing"
      ref="scrimRef"
      class="tt-scrim"
      :style="{ backgroundColor: scrimColor }"
      @click="requestClose"
      @wheel.prevent.self
    ></div>
  </Teleport>
  </template>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { gsap, Flip } from '@/utils/gsapFlip.js';
import Icon from '@/components/icons/Icon.vue';
import UiOrganicShape from '@/components/ui/UiOrganicShape.vue';
import { useTheme } from '@/composables/useTheme.js';
import { COURSE_MUTED, getCourseColor } from '@/utils/courseColors.js';
import { BASE_SLOT_TIMES, COMBINE_SLOT_TIMES } from '@/utils/periodTimes.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({
  course: { type: Object, required: true },
  /** 是否为当前教学周课程，false 时走中性灰配色 */
  active: { type: Boolean, default: true },
  /** 是否处于展开（大卡）态，由父组件以「当前选中的课程」驱动 */
  expanded: { type: Boolean, default: false },
  /** 大节 / 小节模式，决定「节次安排」文案 */
  viewMode: { type: String, default: 'combine' },
  /** 学分：课表页不提供，由父组件从本学期课程列表关联；null 表示未关联到 */
  credit: { type: Number, default: null },
  /** 考核方式（如「分散（46）」「集中（平20末60过20）」）：由父组件从本学期课程列表关联 */
  examWay: { type: String, default: '' },
  /** 是否处于调课模式 */
  rescheduleMode: { type: Boolean, default: false },
  /** 调课模式下是否已被选为待调整课程 */
  selectedForReschedule: { type: Boolean, default: false }
});

const emit = defineEmits([
  'open',
  'close',
  'select-reschedule',
  'drag-start',
  'drag-end',
  'open-moved-out',
  'edit',
  'reschedule',
  'restore',
  'delete',
  'hide-week',
  'restore-cancelled'
]);

const { isDark } = useTheme();

const cardRef = ref(null);
const scrimRef = ref(null);
const titleRef = ref(null);
const locationRef = ref(null);
const teacherRef = ref(null);
const factsRef = ref(null);
const closeRef = ref(null);

/** Flip 参与插值的样式：内边距与圆角随几何一起连续变化 */
const FLIP_PROPS = 'paddingTop,paddingBottom,paddingLeft,paddingRight,borderRadius';
const OPEN_DURATION = 0.52;
const OPEN_EASE = 'power3.out';
const CLOSE_DURATION = 0.36;
const CLOSE_EASE = 'power2.in';

/**
 * 小卡字号（与 .tt-card 的 CSS 一致）与大卡字号（与 .is-open 的 CSS 一致）。
 *
 * 行高一律用 px：GSAP 在 `1.25` 与 `28px` 之间插值会得到无单位/px 混杂的中间值，
 * 折叠时字行会被压扁，因此两端必须同单位。
 */
const MINI_TYPE = { title: [14, '18px'], sub: [12, '16px'], teacher: [11, '14px'] };
const OPEN_TYPE = { title: [22, '28px'], sub: [15, '20px'], teacher: [15, '20px'] };

const closing = ref(false);
const dragging = ref(false);
/** 展开前的 First 状态（点击瞬间从小卡上量取） */
let pendingState = null;
/** 小卡在网格中的位置：退场时作为归位目标 */
let homeRect = null;
let timeline = null;
let lastFocused = null;
let pendingAfterClose = null;

const hasBadges = computed(() =>
  Boolean(
    props.course?.isCancelled ||
    props.course?.category === 'lab' ||
    props.course?.category === 'custom' ||
    props.course?.isRescheduled ||
    props.course?.customTimeText
  )
);

const cardAriaLabel = computed(() => {
  const name = props.course?.courseName || t('course.courseLabel');
  const loc = props.course?.location || t('exam.tbd');
  return props.rescheduleMode ? t('ttCard.selectForMoveAria', { name, loc }) : `${name}, ${loc}`;
});

const reduceMotion = () =>
  typeof window !== 'undefined' && window.matchMedia
    ? window.matchMedia('(prefers-reduced-motion: reduce)').matches
    : false;

const heroStyle = computed(() => {
  return props.active ? getCourseColor(props.course).style : null;
});

const cardStyle = computed(() => {
  const isFloating = props.expanded || props.closing;
  if (isFloating) {
    return {
      backgroundColor: 'var(--md-sys-color-surface-container-low)',
      color: 'var(--md-sys-color-on-surface)',
      boxShadow: '0 28px 60px -12px rgb(0 0 0 / 0.35), 0 8px 20px -8px rgb(0 0 0 / 0.16)'
    };
  }
  return props.active ? getCourseColor(props.course).style : null;
});

const scrimColor = computed(() => (isDark.value ? 'rgba(0, 0, 0, 0.55)' : 'rgba(0, 0, 0, 0.35)'));

/** 节次安排文案：优先展示自定义时间，否则展示标准大节/小节时间 */
const sectionText = computed(() => {
  const course = props.course;
  if (course.customTimeText) {
    return `${course.customTimeText}${course.sectionLabel && !course.sectionLabel.startsWith('自定义') ? ` · ${course.sectionLabel}` : ''}`;
  }
  const slots = props.viewMode === 'combine' ? COMBINE_SLOT_TIMES : BASE_SLOT_TIMES;
  const slot = slots[course.sectionIndex - 1];
  const parts = [];
  if (course.sectionLabel) parts.push(course.sectionLabel);
  if (slot) {
    parts.push(
      props.viewMode === 'combine'
        ? `${t('timetable.periodBlock', { n: course.sectionIndex })} ${slot.time}`
        : `${t('timetable.period', { n: course.sectionIndex })} ${slot.time}`
    );
  }
  return parts.join(' · ');
});

const rows = computed(() => {
  const course = props.course;
  const list = [
    { label: t('ttCard.rowWeeks'), value: course.weeks || '—' },
    { label: course.customTimeText ? t('ttEditor.timeSchedule') : t('ttCard.rowPeriod'), value: sectionText.value || '—' }
  ];
  if (!course.isCustomCourse) {
    list.push({ label: t('course.credit'), value: Number.isFinite(props.credit) ? String(props.credit) : '—' });
    if (props.examWay) {
      list.push({ label: t('courseInfo.assessmentMethod'), value: props.examWay });
    }
  }
  if (course.isRescheduled && course.originSummary) {
    list.push({ label: t('ttCard.rowOrigin'), value: course.originSummary });
  }
  if (course.hoursType) list.push({ label: t('course.type'), value: course.hoursType });
  if (course.note) list.push({ label: t('ttCard.rowNote'), value: course.note });
  if (course.courseSeq) list.push({ label: t('ttCard.rowSeq'), value: course.courseSeq });
  return list;
});

function setType(sizes) {
  gsap.set(titleRef.value, { fontSize: sizes.title[0], lineHeight: sizes.title[1] });
  gsap.set(locationRef.value, { fontSize: sizes.sub[0], lineHeight: sizes.sub[1] });
  gsap.set(teacherRef.value, { fontSize: sizes.teacher[0], lineHeight: sizes.teacher[1] });
}

/**
 * 大卡几何：宽度/高度由 CSS 决定，量出实际尺寸后把左上角固定在屏幕中央。
 *
 * 左上角必须固定 —— 否则宽度动画会让元素不断重新居中，与 Flip 的位移叠加成漂移。
 */
function pinCentered(el) {
  el.style.left = '0px';
  el.style.top = '0px';
  const rect = el.getBoundingClientRect();
  el.style.left = `${Math.round((window.innerWidth - rect.width) / 2)}px`;
  el.style.top = `${Math.round((window.innerHeight - rect.height) / 2)}px`;
}

function onMovedOutClick() {
  emit('open-moved-out', props.course);
}

function onDragStart(event) {
  if (!props.rescheduleMode || !props.active || props.expanded || closing.value) {
    event.preventDefault();
    return;
  }
  dragging.value = true;
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move';
    event.dataTransfer.setData('text/plain', props.course.courseName || 'course');
  }
  emit('drag-start', props.course);
}

function onDragEnd() {
  dragging.value = false;
  emit('drag-end');
}

function triggerAction(eventName, course) {
  pendingAfterClose = () => emit(eventName, course);
  requestClose();
}

function onCardClick() {
  if (props.expanded || closing.value) return;
  if (props.rescheduleMode) {
    emit('select-reschedule', props.course);
    return;
  }
  const el = cardRef.value;
  if (!el) return;
  const rect = el.getBoundingClientRect();
  homeRect = { left: rect.left, top: rect.top, width: rect.width, height: rect.height };
  // ① First：小卡此刻的真实位置 / 尺寸 / 内边距 / 圆角
  pendingState = Flip.getState(el, { props: FLIP_PROPS });
  lastFocused = document.activeElement;
  emit('open', props.course);
  nextTick(playOpen);
}

function playOpen() {
  const el = cardRef.value;
  const scrim = scrimRef.value;
  if (!el || !scrim) return;

  // ① 先把大卡摆到最终位置（此刻仍是终态字号，高度 = 动画落点高度）
  pinCentered(el);
  gsap.set(factsRef.value, { autoAlpha: 0, y: 6 });
  gsap.set(closeRef.value, { autoAlpha: 0, scale: 0.7 });
  gsap.set(scrim, { opacity: 0 });

  const showAll = () => {
    // 收尾：把 FLIP 期间临时放开的最小高度交还 CSS（Last 状态就是按 min-height 量出来的，不会跳）
    if (cardRef.value) cardRef.value.style.minHeight = '';
  };

  if (reduceMotion() || !pendingState) {
    setType(OPEN_TYPE);
    gsap.set(factsRef.value, { autoAlpha: 1, y: 0 });
    gsap.set(closeRef.value, { autoAlpha: 1, scale: 1 });
    timeline = gsap.timeline({ onComplete: showAll });
    timeline.to(scrim, { opacity: 1, duration: 0.15, ease: 'none' }, 0);
    focusClose();
    pendingState = null;
    return;
  }

  /*
   * ② Last 必须按「终态字号」量取，否则 Flip 会以缩回小卡字号后的内容高度作为落点，
   *    动画结束清除行内 height 时卡片回落到真实高度 —— 表现为最后一刻突然变高。
   *    因此 ③ Invert + Play 之后再把文字缩到小卡字号，作为 tween 起点。
   */
  timeline = Flip.from(pendingState, {
    props: FLIP_PROPS,
    scale: false,
    duration: OPEN_DURATION,
    ease: OPEN_EASE
  });
  pendingState = null;
  // Flip 已把起止值写进行内样式，放开 min-height 才能缩回小卡尺寸
  el.style.minHeight = '0px';
  setType(MINI_TYPE);

  timeline
    .to(scrim, { opacity: 1, duration: 0.18, ease: 'none' }, 0)
    // 课程名 / 地点 / 教师就是同一批节点，字号随容器同步放大（共享元素的文字部分）
    .to(
      titleRef.value,
      { fontSize: OPEN_TYPE.title[0], lineHeight: OPEN_TYPE.title[1], duration: OPEN_DURATION, ease: OPEN_EASE },
      0
    )
    .to(
      locationRef.value,
      { fontSize: OPEN_TYPE.sub[0], lineHeight: OPEN_TYPE.sub[1], duration: OPEN_DURATION, ease: OPEN_EASE },
      0
    )
    .to(
      teacherRef.value,
      { fontSize: OPEN_TYPE.teacher[0], lineHeight: OPEN_TYPE.teacher[1], duration: OPEN_DURATION, ease: OPEN_EASE },
      0
    )
    .to(factsRef.value, { autoAlpha: 1, y: 0, duration: 0.26, ease: 'power2.out' }, OPEN_DURATION * 0.3)
    // 关闭按钮只做轻微放大淡入：back.out 的回弹会让小圆钮看起来「弹一下」，与整体共享元素过渡不协调
    .to(
      closeRef.value,
      { autoAlpha: 1, scale: 1, duration: 0.22, ease: 'power2.out', onStart: focusClose },
      OPEN_DURATION * 0.34
    )
    .eventCallback('onComplete', showAll);
}

function focusClose() {
  requestAnimationFrame(() => closeRef.value?.focus?.({ preventScroll: true }));
}

async function requestClose() {
  // 只有已展开的大卡才需要退场流程（Esc 落在小卡上时不应触发）
  if (!props.expanded || closing.value) return;
  closing.value = true;
  const el = cardRef.value;
  if (!el) {
    finish();
    return;
  }
  timeline?.kill();

  // ① First：大卡当前状态
  const openState = Flip.getState(el, { props: FLIP_PROPS });

  if (reduceMotion()) {
    emit('close', props.course);
    finish();
    return;
  }

  // ② 立即切回小卡内容（节点暂时仍留在 body 内，避免被课表网格的 overflow 裁切）
  emit('close', props.course);
  await nextTick();
  if (!cardRef.value) {
    finish();
    return;
  }

  const target = cardRef.value;
  const home = homeRect;
  target.style.minHeight = '0px';
  if (home) {
    target.style.width = `${home.width}px`;
    target.style.height = `${home.height}px`;
    target.style.left = `${home.left}px`;
    target.style.top = `${home.top}px`;
  }

  // ③ 反向 FLIP：同一个元素从大卡几何飞回它在网格里的位置，附属内容与遮罩同步淡出
  timeline = Flip.from(openState, {
    props: FLIP_PROPS,
    scale: false,
    duration: CLOSE_DURATION,
    ease: CLOSE_EASE,
    onComplete: finish
  });

  timeline
    .to([factsRef.value, closeRef.value], { autoAlpha: 0, duration: 0.12, ease: 'power1.out' }, 0)
    .to(scrimRef.value, { opacity: 0, duration: 0.2, ease: 'power1.in' }, 0.06)
    .to(
      titleRef.value,
      { fontSize: MINI_TYPE.title[0], lineHeight: MINI_TYPE.title[1], duration: CLOSE_DURATION, ease: CLOSE_EASE },
      0
    )
    .to(
      locationRef.value,
      { fontSize: MINI_TYPE.sub[0], lineHeight: MINI_TYPE.sub[1], duration: CLOSE_DURATION, ease: CLOSE_EASE },
      0
    )
    .to(
      teacherRef.value,
      { fontSize: MINI_TYPE.teacher[0], lineHeight: MINI_TYPE.teacher[1], duration: CLOSE_DURATION, ease: CLOSE_EASE },
      0
    );
}

/** 收尾：清掉过渡期间的临时行内几何，节点回到网格内的正常流 */
function finish() {
  const el = cardRef.value;
  if (el) {
    el.style.left = '';
    el.style.top = '';
    el.style.width = '';
    el.style.height = '';
    el.style.minHeight = '';
    gsap.set(el, { clearProps: 'transform,opacity,visibility' });
    // 字号也已回落到小卡的 CSS 值，清掉行内样式让后续状态切换完全交给 CSS
    gsap.set([titleRef.value, locationRef.value, teacherRef.value], {
      clearProps: 'fontSize,lineHeight'
    });
  }
  closing.value = false;
  pendingState = null;
  homeRect = null;
  const focused = lastFocused;
  lastFocused = null;
  if (focused && typeof focused.focus === 'function') {
    requestAnimationFrame(() => focused.focus({ preventScroll: true }));
  }
  const afterClose = pendingAfterClose;
  pendingAfterClose = null;
  if (typeof afterClose === 'function') {
    afterClose();
  }
}

function onDocumentKeydown(event) {
  if (event.key === 'Escape' && props.expanded && !closing.value) {
    event.stopPropagation();
    requestClose();
  }
}

watch(
  () => props.expanded,
  (open) => {
    if (typeof document === 'undefined') return;
    if (open) {
      document.addEventListener('keydown', onDocumentKeydown, true);
    } else {
      document.removeEventListener('keydown', onDocumentKeydown, true);
    }
  }
);

onBeforeUnmount(() => {
  if (typeof document !== 'undefined') {
    document.removeEventListener('keydown', onDocumentKeydown, true);
  }
  timeline?.kill();
  if (cardRef.value) gsap.killTweensOf(cardRef.value);
  if (scrimRef.value) gsap.killTweensOf(scrimRef.value);
});
</script>

<style scoped>
/* ---------------- 小卡（默认态） ---------------- */
.tt-card {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  box-sizing: border-box;
  width: 100%;
  height: 100%;
  padding: 11px 12px;
  border-width: 1px;
  border-style: solid;
  border-radius: var(--md-sys-shape-corner-large);
  font-size: 14px;
  line-height: 1.3;
  text-align: left;
  cursor: pointer;
  user-select: none;
  overflow: hidden;
  transition: transform 150ms cubic-bezier(0.22, 1, 0.36, 1), box-shadow 150ms ease, border-color 150ms ease;
}

.tt-card:not(.is-floating):hover {
  transform: translateY(-2px);
}

.tt-card:not(.is-floating):active {
  transform: scale(0.985);
}

.tt-card.is-reschedule-selectable {
  cursor: grab;
}

.tt-card.is-reschedule-selectable:hover {
  outline: 2px dashed var(--md-sys-color-primary);
  outline-offset: -2px;
}

.tt-card.is-dragging {
  opacity: 0.45;
  cursor: grabbing;
}

.tt-card.is-reschedule-selected {
  outline: 2.5px solid var(--md-sys-color-primary);
  outline-offset: 1px;
  box-shadow: 0 0 0 4px var(--app-color-primary-soft);
}

.tt-card.is-reschedule-disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.tt-tag {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: 9999px;
  font-size: 10px;
  line-height: 14px;
  font-weight: 600;
}

.tt-tag--lab {
  background-color: var(--app-color-warning-container);
  color: var(--app-color-warning);
}

.tt-tag--custom {
  background-color: var(--md-sys-color-tertiary-container);
  color: var(--md-sys-color-on-tertiary-container);
}

.tt-tag--resched {
  background-color: var(--md-sys-color-primary-container);
  color: var(--md-sys-color-on-primary-container);
}

.tt-tag--time {
  background-color: color-mix(in srgb, currentColor 11%, transparent);
  color: inherit;
}

.tt-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.tt-action-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 6px 12px;
  border-radius: 9999px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid color-mix(in srgb, currentColor 22%, transparent);
  background-color: color-mix(in srgb, currentColor 8%, transparent);
  color: inherit;
  cursor: pointer;
  transition: background-color 150ms ease;
}

.tt-action-btn:hover {
  background-color: color-mix(in srgb, currentColor 16%, transparent);
}

.tt-action-btn--danger {
  color: var(--app-color-danger);
  border-color: var(--app-color-danger-border);
  background-color: var(--app-color-danger-container);
}

.tt-title {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 14px;
  line-height: 18px;
  font-weight: 700;
  letter-spacing: -0.01em;
  overflow-wrap: anywhere;
}

.tt-location {
  margin-top: 6px;
  font-size: 12px;
  line-height: 16px;
  opacity: 0.8;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tt-teacher {
  margin-top: 6px;
  font-size: 11px;
  line-height: 14px;
  opacity: 0.75;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tt-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

/*
 * 卡片高度在 FLIP 期间从大卡尺寸动画回小卡尺寸，内容会短暂高于盒子。
 * 若允许这些行参与 flex 收缩，带 overflow:hidden（省略号）的文本行会被压扁成一条，
 * 观感就是「字体高度被压缩」——因此一律不参与收缩，超出部分交给卡片的 overflow 裁切。
 */
.tt-top,
.tt-teacher,
.tt-facts {
  flex: none;
}

/* ---------------- 展开态：同一个节点，脱离网格后铺到屏幕中央 ---------------- */
.tt-card.is-floating {
  position: fixed;
  z-index: 71;
  width: min(100vw - 48px, 520px);
  height: auto;
  border-width: 0;
  /* 高度贴合内容（明细行数少的课程不会再被撑出大片空白），只留一个很低的兜底 */
  min-height: 200px;
  max-height: calc(100vh - 64px);
  cursor: default;
  overflow: hidden;
  opacity: 1;
  /*
   * 关键：展开/收起期间位移与尺寸完全交给 GSAP Flip（它用 transform: translate 插值）。
   * 若这里仍保留 transform 的 CSS transition，每一帧写值都会被浏览器再补一段 150ms 缓动，
   * 卡片会滞后于目标点、收尾时又被追平，观感就是多余的弹跳。
   */
  transition: none;
}

/* 大卡视觉：内边距 / 圆角 / 字号（FLIP 会以这些终值参与插值） */
.tt-card.is-open {
  padding: 16px;
  border-radius: 26px;
  /* 课程名 / 地点 / 教师成组靠上，明细紧随其后（不再用 auto 撑开间距） */
  justify-content: flex-start;
}

.tt-hero {
  position: relative;
  overflow: hidden;
  border-radius: 18px;
  padding: 18px;
  background-color: var(--md-sys-color-surface-container-high);
}

.tt-facts-card {
  border-radius: 18px;
  padding: 8px 16px;
  background-color: var(--app-color-card-surface);
}

.tt-card.is-open .tt-facts {
  margin-top: 12px;
}

.tt-card.is-open .tt-title {
  font-size: 22px;
  line-height: 28px;
}

.tt-card.is-open .tt-location,
.tt-card.is-open .tt-teacher {
  margin-top: 6px;
  font-size: 15px;
  line-height: 20px;
  white-space: normal;
  overflow: visible;
  opacity: 0.85;
}

.tt-close {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 9999px;
  border: none;
  padding: 0;
  cursor: pointer;
  color: inherit;
  /* Android：content 色 10% 透明底；color-mix 不支持时退回浅灰 */
  background-color: rgba(0, 0, 0, 0.06);
  background-color: color-mix(in srgb, currentColor 10%, transparent);
}

.tt-close:hover {
  background-color: rgba(0, 0, 0, 0.1);
  background-color: color-mix(in srgb, currentColor 20%, transparent);
}

.tt-facts {
  margin-top: 4px;
}

.tt-row {
  display: flex;
  align-items: flex-start;
  padding: 8px 0;
}

.tt-row-label {
  flex: none;
  width: 80px;
  font-size: 13px;
  opacity: 0.55;
}

.tt-row-value {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 14px;
  font-weight: 500;
  overflow-wrap: anywhere;
}

/* ---------------- 遮罩 ---------------- */
.tt-scrim {
  position: fixed;
  inset: 0;
  z-index: 70;
  /* 直接模糊遮罩背后的课表（等价 Android 的 12dp blur，且不会让卡片变成被包含的固定定位元素） */
  -webkit-backdrop-filter: blur(12px);
  backdrop-filter: blur(12px);
}

@media (prefers-reduced-motion: reduce) {
  .tt-card,
  .tt-card:not(.is-floating):hover,
  .tt-card:not(.is-floating):active {
    transition: none;
    transform: none;
  }
  .tt-scrim {
    -webkit-backdrop-filter: none;
    backdrop-filter: none;
  }
}
</style>
