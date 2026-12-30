<template>
  <aside
    :class="[
      'h-screen flex flex-col bg-[var(--md-sys-color-surface-container-low)] select-none overflow-hidden',
      // Desktop layout：主区域自己滚动（见 AppLayout 的 main），侧栏和页面同高即可。
      // 不要再加 sticky 偏移——外层 flex 行本身是 sticky 的滚动容器（overflow-hidden）。
      // top/bottom 必须显式归零：v-overlay-scroll 会给滚动容器的父元素（也就是这里）
      // 注入内联 position: relative，下面移动端的 top-0 / bottom-0 会因此生效。
      'lg:static lg:top-auto lg:bottom-auto lg:left-auto lg:shrink-0 lg:z-30 lg:rounded-r-[var(--md-sys-shape-corner-extra-large-increased)]',
      'lg:transition-[width,background-color] lg:duration-300 lg:ease-[cubic-bezier(0.2,0,0,1)]',
      isCollapsedState ? 'lg:w-[80px]' : 'lg:w-[288px]',
      // Mobile / Responsive overlay layout
      'fixed top-0 bottom-0 left-0 z-50 w-[288px] rounded-r-[var(--md-sys-shape-corner-extra-large-increased)] transition-transform duration-300 ease-out',
      mobileOpen ? 'translate-x-0 shadow-[var(--md-sys-elevation-level3)] lg:shadow-none' : '-translate-x-full lg:translate-x-0'
    ]"
  >
    <!-- Brand / Header -->
    <div class="h-[72px] flex items-center px-4 overflow-hidden shrink-0">
      <div class="flex items-center min-w-0">
        <div class="w-11 h-11 flex items-center justify-center shrink-0">
          <div class="w-10 h-10 rounded-full overflow-hidden shrink-0 flex items-center justify-center bg-[var(--md-sys-color-surface-container-high)]">
            <img
              :src="logoUrl"
              alt="HRBUST"
              class="w-full h-full object-cover shrink-0"
            />
          </div>
        </div>
        <div
          :class="[
            'ml-2.5 min-w-0 flex-1 whitespace-nowrap overflow-hidden transition-opacity duration-300 ease-[cubic-bezier(0.2,0,0,1)]',
            isCollapsedState ? 'opacity-0' : 'opacity-100'
          ]"
        >
          <div class="font-semibold text-[15px] leading-tight text-[var(--md-sys-color-on-surface)] tracking-tight truncate">
            BetterHRBUST
          </div>
          <div class="text-[11px] text-[var(--app-color-on-surface-muted)] truncate mt-0.5">哈理工教务在线</div>
        </div>
      </div>
    </div>

    <!-- Navigation List：折叠时隐藏滚动条，展开时使用内收细滚动条，不占布局宽度 -->
    <div
      class="relative flex-1 min-h-0 overflow-hidden"
      @pointerenter="onNavEnter"
      @pointerleave="onNavLeave"
    >
      <nav
        ref="navRef"
        aria-label="主导航"
        :class="[
          'sidebar-nav-scroll relative h-full w-full overflow-y-auto overflow-x-hidden pb-4 transition-[padding] duration-300 ease-[cubic-bezier(0.2,0,0,1)]',
          isCollapsedState ? 'px-3.5' : 'px-3'
        ]"
        @scroll.passive="onNavScroll"
      >
        <!-- 背景层：hover 底在下，选中胶囊在上，胶囊滑过时压住 hover -->
        <span
          v-if="hoverIndex >= 0 && hoverIndex !== activeIndex"
          aria-hidden="true"
          class="pointer-events-none absolute z-0 h-12 rounded-[var(--md-sys-shape-corner-full)] bg-[var(--md-sys-color-surface-container-high)] transition-transform duration-200 ease-[cubic-bezier(0.2,0,0,1)]"
          :class="isCollapsedState ? 'left-3.5 right-3.5' : 'left-3 right-3'"
          :style="{ transform: `translateY(${hoverTop}px)` }"
        />
        <span
          v-if="pillReady && activeIndex >= 0"
          aria-hidden="true"
          class="pointer-events-none absolute z-0 h-12 rounded-[var(--md-sys-shape-corner-full)] bg-[var(--md-sys-color-secondary-container)]"
          :class="[
            isCollapsedState ? 'left-3.5 right-3.5' : 'left-3 right-3',
            pillTracking ? '' : 'transition-transform duration-[350ms] ease-[cubic-bezier(0.2,0,0,1)]'
          ]"
          :style="{ transform: `translateY(${pillTop}px)` }"
        />
      <div
        v-for="group in navGroups"
        :key="group.title"
        :class="[
          'relative z-[1] transition-[margin-top] duration-300 ease-[cubic-bezier(0.2,0,0,1)]',
          isCollapsedState ? 'mt-0' : 'mt-2.5 first:mt-0'
        ]"
      >
        <div
          :class="[
            'flex items-center px-3 overflow-hidden select-none transition-[height,margin-bottom,opacity] duration-300 ease-[cubic-bezier(0.2,0,0,1)]',
            isCollapsedState ? 'h-0 mb-0 opacity-0' : 'h-6 mb-0.5 opacity-100'
          ]"
        >
          <span
            class="text-[11px] font-semibold tracking-[0.08em] uppercase text-[var(--app-color-on-surface-muted)] whitespace-nowrap overflow-hidden truncate"
          >
            {{ group.title }}
          </span>
        </div>
        <div class="flex flex-col">
          <button
            v-for="item in group.items"
            :key="item.id"
            type="button"
            :data-nav-id="item.id"
            :aria-label="isCollapsedState ? item.label : undefined"
            :aria-current="activeTab === item.id ? 'page' : undefined"
            :class="[
              'relative w-full h-12 flex items-center rounded-[var(--md-sys-shape-corner-full)] text-[14px] cursor-pointer select-none group overflow-hidden active:scale-[0.98] transition-colors duration-150',
              activeTab === item.id
                ? 'text-[var(--md-sys-color-on-secondary-container)] font-medium'
                : 'text-[var(--md-sys-color-on-surface-variant)] font-medium hover:text-[var(--md-sys-color-on-surface)]'
            ]"
            @click="$emit('update:activeTab', item.id)"
            @mouseenter="onItemEnter(item, $event)"
            @mouseleave="onItemLeave"
          >
            <div
              class="w-12 h-12 flex items-center justify-center shrink-0 transition-transform duration-300 ease-[cubic-bezier(0.2,0,0,1)]"
              :class="isCollapsedState ? 'scale-125' : 'scale-100'"
            >
              <Icon
                :name="item.icon"
                customClass="w-5 h-5 shrink-0 transition-transform duration-200 group-hover:scale-105"
              />
            </div>
            <!-- 文字始终保留在 DOM 中，只淡入淡出：nowrap + overflow-hidden 保证宽度变化时不会换行、不会改变高度 -->
            <span
              :class="[
                'ml-1 pr-3 truncate whitespace-nowrap overflow-hidden select-none transition-opacity duration-300 ease-[cubic-bezier(0.2,0,0,1)]',
                isCollapsedState ? 'opacity-0' : 'opacity-100'
              ]"
              :aria-hidden="isCollapsedState ? 'true' : undefined"
            >
              {{ item.label }}
            </span>
          </button>
        </div>
      </div>
      </nav>

      <!-- 展开态专属内收细滚动条（绝对定位，不增加宽度；折叠态完全不渲染） -->
      <div
        v-if="!isCollapsedState && navScroll.scrollable"
        aria-hidden="true"
        class="pointer-events-none absolute inset-y-1 right-[3px] w-[6px] z-20 transition-opacity duration-200"
        :class="navScroll.visible ? 'opacity-100' : 'opacity-0'"
      >
        <div
          class="pointer-events-auto absolute right-0 rounded-full cursor-grab active:cursor-grabbing transition-[width,opacity,background-color] duration-150"
          :class="[
            navScroll.dragging
              ? 'w-[4px] opacity-85 bg-[var(--md-sys-color-primary)]'
              : navScroll.active
                ? 'w-[3px] opacity-55 bg-[var(--md-sys-color-outline)] hover:w-[4px] hover:opacity-80'
                : 'w-[3px] opacity-25 bg-[var(--md-sys-color-outline)] hover:w-[4px] hover:opacity-75'
          ]"
          :style="{ top: `${navScroll.top}px`, height: `${navScroll.height}px` }"
          @pointerdown.prevent="onThumbDown"
        />
      </div>
    </div>

    <slot name="mascot-hint" />

    <!-- Bottom User Area：用户身份 + AI 入口 -->
    <div class="p-3 shrink-0 flex items-center gap-1.5 overflow-hidden">
      <button
        type="button"
        class="flex-1 min-w-0 h-[56px] px-1.5 flex items-center text-left rounded-[var(--md-sys-shape-corner-full)] cursor-pointer hover:bg-[var(--md-sys-color-surface-container)] transition-colors duration-150 active:scale-[0.98] select-none overflow-hidden group"
        :title="isLoggedIn ? '已登录 · 点击可切换账号或重新认证' : '登录教务在线'"
        @click="openLoginModal()"
      >
        <div class="w-10 h-10 flex items-center justify-center shrink-0">
          <UiOrganicIcon
            shape="cookie"
            :tone="isLoggedIn ? 'primary-solid' : 'surface'"
            size="md"
          >
            <span class="font-bold text-sm leading-none">
              {{ isLoggedIn && userProfile.realName ? userProfile.realName.slice(0, 1) : '?' }}
            </span>
          </UiOrganicIcon>
        </div>
        <div
          :class="[
            'ml-2 min-w-0 flex-1 leading-tight whitespace-nowrap overflow-hidden transition-opacity duration-300 ease-[cubic-bezier(0.2,0,0,1)]',
            isCollapsedState ? 'opacity-0' : 'opacity-100'
          ]"
          :aria-hidden="isCollapsedState ? 'true' : undefined"
        >
          <div class="text-[13px] font-semibold text-[var(--md-sys-color-on-surface)] truncate">
            {{ isLoggedIn ? (userProfile.realName || '已登录') : '未登录' }}
          </div>
          <div class="text-[11px] text-[var(--app-color-on-surface-muted)] num-tabular truncate mt-0.5">
            {{ isLoggedIn ? (userProfile.studentNumber || studentNumber) : '点击登录教务' }}
          </div>
        </div>
      </button>

      <!-- AI 对话入口：与用户身份同一行，位于名称右侧；折叠时随文字一起淡出并收起宽度 -->
      <button
        type="button"
        data-bth-mascot-trigger
        :aria-label="aiOpen ? '关闭 AI 对话' : '打开 AI 对话'"
        :title="aiOpen ? '关闭 AI 对话 (Ctrl+J)' : '打开 AI 对话 (Ctrl+J)'"
        :aria-hidden="isCollapsedState ? 'true' : undefined"
        :tabindex="isCollapsedState ? -1 : 0"
        class="hidden lg:flex shrink-0 h-10 rounded-full items-center justify-center cursor-pointer overflow-hidden transition-[max-width,opacity,transform,box-shadow] duration-300 ease-[cubic-bezier(0.2,0,0,1)] active:scale-95 group"
        :class="[
          isCollapsedState ? 'max-w-0 opacity-0' : 'max-w-[40px] opacity-100',
          aiOpen
            ? 'ring-2 ring-[var(--md-sys-color-primary)] ring-offset-2 ring-offset-[var(--md-sys-color-surface-container-low)]'
            : 'hover:scale-105'
        ]"
        @click="handleAiToggle"
      >
        <img :src="aiCopilotUrl" alt="AI 助手" class="w-10 h-10 rounded-full object-cover shrink-0" />
      </button>
    </div>

    <!-- 折叠态：右侧呼出的导航名称卡片（Teleport 到 body，避免被侧栏 overflow 裁切） -->
    <Teleport to="body">
      <div
        v-if="tooltip.label"
        class="fixed z-[60] pointer-events-none"
        :style="tooltipStyle"
        aria-hidden="true"
      >
        <div class="-translate-y-1/2 whitespace-nowrap rounded-[var(--md-sys-shape-corner-extra-small)] bg-[var(--md-sys-color-inverse-surface)] px-2 py-1 text-[11px] leading-4 font-medium tracking-[0.5px] text-[var(--md-sys-color-inverse-on-surface)] shadow-[var(--md-sys-elevation-level1)]">
          {{ tooltip.label }}
        </div>
      </div>
    </Teleport>
  </aside>
</template>

<script setup>
import { ref, reactive, computed, nextTick, onMounted, onUnmounted, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import UiOrganicIcon from '@/components/ui/UiOrganicIcon.vue';
import logoUrl from '@/assets/BetterHRBUST.png';
import aiCopilotUrl from '@/assets/ai-copilot.webp';
import { isUserscript } from '@/utils/platform.js';
import { useSession } from '@/composables/useSession.js';
import { useAiChat } from '@/composables/useAiChat.js';

// 意见反馈走独立服务端接口：Web 同源反代、桌面端直连公共服务端（见 services/feedback.js），油猴端无服务链路不提供入口
const feedbackAvailable = !isUserscript;

const { isLoggedIn, userProfile, studentNumber, openLoginModal } = useSession();
const { open: aiOpen, toggle: toggleAi } = useAiChat();

const props = defineProps({
  activeTab: {
    type: String,
    default: 'dashboard'
  },
  isCollapsed: {
    type: Boolean,
    default: false
  },
  mobileOpen: {
    type: Boolean,
    default: false
  }
});

const emit = defineEmits(['update:activeTab', 'close', 'collapse']);

const isMobile = ref(false);

/** 从侧栏打开 AI：移动端关闭抽屉，桌面端折叠为图标栏，把空间让给对话 */
function handleAiToggle() {
  const wasOpen = aiOpen.value;
  toggleAi();
  if (!wasOpen) {
    emit('close');
    emit('collapse');
  }
}

function checkMobile() {
  if (typeof window !== 'undefined') {
    isMobile.value = window.innerWidth < 1024;
  }
}

onMounted(() => {
  checkMobile();
  window.addEventListener('resize', checkMobile);
});

onUnmounted(() => {
  window.removeEventListener('resize', checkMobile);
  window.clearTimeout(tooltipTimer);
});

const isCollapsedState = computed(() => {
  if (isMobile.value) return false;
  return props.isCollapsed;
});

/* ---------------- 折叠态导航名称提示 ----------------
   鼠标进入某个按钮时，在侧栏右侧呼出名称卡片；
   按钮之间移动时只更新位置（卡片上下平滑滑动），离开后自动淡出。 */
const tooltip = reactive({ visible: false, label: '', x: 0, y: 0 });
let tooltipTimer = 0;

const tooltipStyle = computed(() => ({
  left: `${tooltip.x}px`,
  top: `${tooltip.y}px`,
  opacity: tooltip.visible ? '1' : '0',
  transform: tooltip.visible ? 'translateX(0)' : 'translateX(-4px)',
  // 隐藏时先就位再淡入（不补间 top），避免第一次出现时从屏幕顶部滑下来
  transition: tooltip.visible
    ? 'top 150ms cubic-bezier(0.2, 0, 0, 1), opacity 160ms cubic-bezier(0.2, 0, 0, 1), transform 160ms cubic-bezier(0.2, 0, 0, 1)'
    : 'opacity 140ms cubic-bezier(0.3, 0, 0.8, 0.15), transform 140ms cubic-bezier(0.3, 0, 0.8, 0.15)'
}));

async function showTooltip(item, event) {
  if (!isCollapsedState.value) return;
  const el = event?.currentTarget;
  if (!el) return;
  window.clearTimeout(tooltipTimer);

  const rect = el.getBoundingClientRect();
  const rail = el.closest('aside')?.getBoundingClientRect();
  tooltip.label = item.label;
  tooltip.x = Math.round((rail ? rail.right : rect.right) + 10);
  tooltip.y = Math.round(rect.top + rect.height / 2);

  if (!tooltip.visible) {
    await nextTick();
  }
  tooltip.visible = true;
}

function scheduleHideTooltip() {
  window.clearTimeout(tooltipTimer);
  tooltipTimer = window.setTimeout(() => {
    tooltip.visible = false;
  }, 90);
}

function hideTooltipNow() {
  window.clearTimeout(tooltipTimer);
  tooltip.visible = false;
}

// 展开侧栏后不再需要名称提示；同步刷新内收细滚动条位置
watch(isCollapsedState, (collapsed) => {
  if (!collapsed) {
    window.clearTimeout(tooltipTimer);
    tooltip.visible = false;
  }
  nextTick(() => updateNavScroll());
});

const navRef = ref(null);
const navScroll = reactive({
  scrollable: false,
  visible: false,
  active: false,
  dragging: false,
  hovering: false,
  top: 0,
  height: 32
});
let navHideTimer = 0;
let navDragStartY = 0;
let navDragStartTop = 0;
let navResizeObserver = null;

function updateNavScroll() {
  const el = navRef.value;
  if (!el) return;
  const scrollable = el.scrollHeight > el.clientHeight + 1;
  navScroll.scrollable = scrollable;
  if (!scrollable) {
    navScroll.visible = false;
    return;
  }
  const trackHeight = Math.max(0, el.clientHeight - 8);
  const ratio = Math.min(1, el.clientHeight / el.scrollHeight);
  const height = Math.max(28, Math.round(trackHeight * ratio));
  const maxTop = Math.max(0, trackHeight - height);
  const maxScroll = Math.max(1, el.scrollHeight - el.clientHeight);
  navScroll.height = height;
  navScroll.top = Math.round(maxTop * (el.scrollTop / maxScroll));
}

function scheduleNavHide() {
  if (navScroll.dragging || navScroll.hovering) return;
  window.clearTimeout(navHideTimer);
  navHideTimer = window.setTimeout(() => {
    if (!navScroll.dragging && !navScroll.hovering) {
      navScroll.visible = false;
      navScroll.active = false;
    }
  }, 850);
}

function onNavEnter() {
  navScroll.hovering = true;
  updateNavScroll();
  if (navScroll.scrollable) {
    navScroll.visible = true;
  }
}

function onNavLeave() {
  navScroll.hovering = false;
  scheduleNavHide();
}

function onNavScroll() {
  hideTooltipNow();
  updateNavScroll();
  if (!navScroll.scrollable) return;
  navScroll.visible = true;
  navScroll.active = true;
  window.clearTimeout(navHideTimer);
  navHideTimer = window.setTimeout(() => {
    navScroll.active = false;
    if (!navScroll.dragging && !navScroll.hovering) {
      navScroll.visible = false;
    }
  }, 850);
}

function onThumbMove(event) {
  const el = navRef.value;
  if (!navScroll.dragging || !el) return;
  const trackHeight = Math.max(1, el.clientHeight - 8);
  const maxTop = Math.max(1, trackHeight - navScroll.height);
  const nextTop = Math.max(0, Math.min(maxTop, navDragStartTop + (event.clientY - navDragStartY)));
  const maxScroll = Math.max(0, el.scrollHeight - el.clientHeight);
  el.scrollTop = (nextTop / maxTop) * maxScroll;
}

function onThumbUp() {
  if (!navScroll.dragging) return;
  navScroll.dragging = false;
  window.removeEventListener('pointermove', onThumbMove);
  window.removeEventListener('pointerup', onThumbUp);
  scheduleNavHide();
}

function onThumbDown(event) {
  navScroll.dragging = true;
  navScroll.visible = true;
  navDragStartY = event.clientY;
  navDragStartTop = navScroll.top;
  window.addEventListener('pointermove', onThumbMove);
  window.addEventListener('pointerup', onThumbUp);
}

onMounted(() => {
  updateNavScroll();
  if (typeof ResizeObserver === 'function' && navRef.value) {
    navResizeObserver = new ResizeObserver(() => updateNavScroll());
    navResizeObserver.observe(navRef.value);
  }
});

onUnmounted(() => {
  window.clearTimeout(navHideTimer);
  window.removeEventListener('pointermove', onThumbMove);
  window.removeEventListener('pointerup', onThumbUp);
  navResizeObserver?.disconnect();
});

const navGroups = [
  {
    title: '教务处门户',
    items: [{ id: 'portal', label: '门户与公告', icon: 'notice' }]
  },
  {
    title: '日常查询',
    items: [
      { id: 'dashboard', label: '概览', icon: 'dashboard' },
      { id: 'timetable', label: '智能课程表', icon: 'timetable' },
      { id: 'exam', label: '考试日程与倒计时', icon: 'exam' },
      { id: 'elective', label: '选课中心', icon: 'elective' }
    ]
  },
  {
    title: '学业与工具',
    items: [
      { id: 'score', label: '成绩与GPA分析', icon: 'score' },
      { id: 'program', label: '培养方案与学分', icon: 'program' },
      { id: 'process', label: '教学进程与阶段', icon: 'process' },
      { id: 'course', label: '我的课程名录', icon: 'course' },
      { id: 'course-search', label: '课程库检索', icon: 'search' },
      { id: 'skill-test', label: '等级考试成绩', icon: 'score' },
      { id: 'classroom', label: '空教室与自习', icon: 'classroom' },
      { id: 'evaluation', label: '教学评价助手', icon: 'evaluation' },
      { id: 'resources', label: '资料查找', icon: 'resources' }
    ]
  },
  {
    title: '教务原生',
    items: [
      { id: 'native', label: '选课与报名入口', icon: 'external-link' }
    ]
  },
  {
    title: '信息与系统',
    items: [
      { id: 'profile', label: '学籍档案与隐私', icon: 'profile' },
      { id: 'notice', label: '教学公告与校历', icon: 'notice' },
      // 意见反馈依赖服务端接口，油猴端不接入
      ...(feedbackAvailable ? [{ id: 'feedback', label: '意见反馈', icon: 'message' }] : []),
      { id: 'settings', label: '设置与系统状态', icon: 'settings' }
    ]
  }
];

/* ---------------- 选中/悬停胶囊 ---------------- */
const flatItems = computed(() => navGroups.flatMap((g) => g.items));
const activeIndex = computed(() => flatItems.value.findIndex((it) => it.id === props.activeTab));
const hoveredTab = ref('');
const hoverIndex = computed(() => flatItems.value.findIndex((it) => it.id === hoveredTab.value));

const pillTop = ref(0);
const hoverTop = ref(0);
const pillReady = ref(false);
const pillTracking = ref(false);

// 返回按钮在滚动内容里的 y（相对 nav 顶部），用 rect 计算，不依赖 offsetParent
function topOf(id, nav) {
  const btn = nav.querySelector(`[data-nav-id="${id}"]`);
  if (!btn) return 0;
  const navRect = nav.getBoundingClientRect();
  const btnRect = btn.getBoundingClientRect();
  return btnRect.top - navRect.top + nav.scrollTop;
}

function measurePills() {
  const nav = navRef.value;
  if (!nav) return;
  if (activeIndex.value >= 0) {
    pillTop.value = topOf(props.activeTab, nav);
    pillReady.value = true;
  }
  if (hoverIndex.value >= 0) hoverTop.value = topOf(hoveredTab.value, nav);
}

// 折叠/展开时组标题和间距有 300ms 过渡，期间逐帧跟随；
// 只在这 340ms 内关闭 CSS transition，否则胶囊会追不上
function trackPillsDuringLayoutChange() {
  pillTracking.value = true;
  const end = performance.now() + 340;
  const tick = () => {
    measurePills();
    if (performance.now() < end) requestAnimationFrame(tick);
    else pillTracking.value = false;
  };
  requestAnimationFrame(tick);
}

function onItemEnter(item, event) {
  hoveredTab.value = item.id;
  const nav = navRef.value;
  if (nav) hoverTop.value = topOf(item.id, nav); // 先定位再渲染，避免从顶部飞进来
  showTooltip(item, event);
}

function onItemLeave() {
  hoveredTab.value = '';
  scheduleHideTooltip();
}

watch(
  () => props.activeTab,
  async () => {
    await nextTick();
    measurePills();
    // 只在切换时滚，不能每帧调，否则用户手动滚动会被拽回来
    const btn = navRef.value?.querySelector(`[data-nav-id="${props.activeTab}"]`);
    const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
    btn?.scrollIntoView({ block: 'nearest', behavior: reduce ? 'auto' : 'smooth' });
  }
);

watch(hoveredTab, async () => {
  await nextTick();
  measurePills();
});

watch(isCollapsedState, async () => {
  await nextTick();
  trackPillsDuringLayoutChange();
});

onMounted(() => {
  measurePills();
  window.addEventListener('resize', measurePills);
});

onUnmounted(() => {
  window.removeEventListener('resize', measurePills);
});
</script>
