<template>
  <header
    class="h-[68px] px-5 sm:px-8 lg:px-10 z-20 bg-[var(--md-surface)] flex items-center justify-between gap-3 transition-colors duration-200"
  >
    <!-- 左侧：侧栏折叠 + 当前页面与周次定位 -->
    <div class="flex items-center gap-3 min-w-0">
      <button
        type="button"
        class="w-10 h-10 rounded-full bg-[var(--md-card-surface)] text-[var(--ink-secondary)] hover:bg-[var(--md-surface-container-high)] hover:text-[var(--ink-primary)] cursor-pointer transition-all duration-200 active:scale-95 flex items-center justify-center shrink-0"
        :title="isCollapsed ? '展开侧边栏' : '折叠侧边栏'"
        :aria-label="isCollapsed ? '展开侧边栏' : '折叠侧边栏'"
        @click="$emit('toggle-sidebar')"
      >
        <Icon :name="isCollapsed ? 'expand' : 'collapse'" customClass="w-[18px] h-[18px]" />
      </button>

      <div class="flex items-center gap-2.5 min-w-0">
        <h1 class="text-[19px] font-bold text-[var(--ink-primary)] tracking-tight truncate">
          {{ activeTitle }}
        </h1>
        <span
          class="hidden sm:inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-[12px] font-semibold num-tabular shrink-0 transition-colors"
          :class="isSchoolHoliday
            ? 'bg-[var(--md-surface-container-high)] text-[var(--ink-secondary)]'
            : 'bg-[var(--md-primary-container)] text-[var(--md-on-primary-container)]'"
        >
          {{ isSchoolHoliday ? '假期中' : `第 ${currentWeek} 周` }}
        </span>
      </div>
    </div>

    <!-- 右侧操作区：会话提示 + 手动同步 + 主题切换 -->
    <div class="flex items-center gap-2 shrink-0">
      <div v-if="shouldShowSessionBanner" class="flex items-center gap-1.5 pl-3 pr-1 py-1 rounded-full bg-[var(--sem-warning-soft)] text-[var(--sem-warning)] text-[12.5px]">
        <span class="w-1.5 h-1.5 rounded-full bg-[var(--sem-warning)] shrink-0" />
        <span class="hidden sm:inline font-medium">会话已失效</span>
        <button
          type="button"
          class="hidden sm:inline-block px-2 py-0.5 rounded-full font-medium hover:bg-[var(--sem-warning-soft)] cursor-pointer transition-colors"
          @click="dismissSessionPrompt"
        >
          忽略
        </button>
        <button
          type="button"
          class="px-2.5 py-1 rounded-full bg-[var(--sem-warning)] text-white font-medium cursor-pointer transition-opacity hover:opacity-90"
          @click="openLoginModal"
        >
          重登
        </button>
      </div>

      <!-- 数据刷新：登录后教务数据不再自动获取，仅此处手动触发全量同步 -->
      <button
        v-if="isLoggedIn || isSessionExpired"
        type="button"
        class="h-10 w-10 justify-center px-0 gap-0 sm:w-auto sm:px-4 sm:gap-2 rounded-full bg-[var(--md-primary-container)] text-[var(--md-on-primary-container)] hover:brightness-[0.97] cursor-pointer transition-all duration-200 active:scale-[0.97] flex items-center text-[13px] font-semibold disabled:opacity-65 disabled:cursor-wait"
        :title="`手动刷新教务数据（上次同步：${lastSyncText}）`"
        :disabled="syncing"
        @click="handleRefresh"
      >
        <UiLoadingIndicator v-if="syncing" size="sm" label="同步中" />
        <Icon v-else name="refresh" customClass="w-4 h-4 shrink-0" />
        <span class="hidden sm:inline">{{ syncing ? '同步中' : '同步数据' }}</span>
      </button>

      <!-- 手机 / 平板：AI 入口放在顶栏（宽屏使用侧栏底部入口） -->
      <button
        type="button"
        :aria-label="aiOpen ? '关闭 AI 对话' : '打开 AI 对话'"
        :title="aiOpen ? '关闭 AI 对话 (Ctrl+J)' : '打开 AI 对话 (Ctrl+J)'"
        class="lg:hidden w-9 h-9 rounded-full flex items-center justify-center cursor-pointer transition-all duration-200 active:scale-95 shrink-0 overflow-hidden"
        :class="
          aiOpen
            ? 'ring-2 ring-[var(--md-primary)] ring-offset-2 ring-offset-[var(--md-surface)]'
            : 'hover:scale-105'
        "
        @click="toggleAi"
      >
        <img :src="aiCopilotUrl" alt="AI 助手" class="w-full h-full object-cover" />
      </button>

      <button
        type="button"
        class="w-10 h-10 rounded-full bg-[var(--md-card-surface)] text-[var(--ink-secondary)] hover:bg-[var(--md-surface-container-high)] hover:text-[var(--ink-primary)] cursor-pointer transition-all duration-200 active:scale-95 flex items-center justify-center shrink-0 group"
        :title="isDark ? '切换浅色模式' : '切换深色模式'"
        :aria-label="isDark ? '切换浅色模式' : '切换深色模式'"
        @click="toggleTheme"
      >
        <Icon :name="isDark ? 'sun' : 'moon'" customClass="w-[18px] h-[18px] transition-transform duration-300 group-hover:rotate-45" />
      </button>
    </div>
  </header>
</template>

<script setup>
import { computed } from 'vue';
import { useTheme } from '@/composables/useTheme.js';
import Icon from '@/components/icons/Icon.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useToast } from '@/composables/useToast.js';
import { useAiChat } from '@/composables/useAiChat.js';
import aiCopilotUrl from '@/assets/ai-copilot.webp';
import { TAB_TITLES } from '@/utils/tabTitles.js';

const { isDark, toggleTheme } = useTheme();
const { open: aiOpen, toggle: toggleAi } = useAiChat();
const {
  isLoggedIn,
  isSessionExpired,
  currentWeek,
  isSchoolHoliday,
  shouldShowSessionBanner,
  dismissSessionPrompt,
  openLoginModal,
  navigateTo
} = useSession();
const { syncing, lastSyncText, refreshAll } = useAcademicData();
const { showToast } = useToast();

const props = defineProps({
  isCollapsed: {
    type: Boolean,
    default: false
  },
  activeTab: {
    type: String,
    default: 'dashboard'
  }
});

defineEmits(['toggle-sidebar', 'navigate']);

const activeTitle = computed(() => TAB_TITLES[props.activeTab] || 'BetterHRBUST');

async function handleRefresh() {
  const res = await refreshAll();
  if (res.expired) {
    showToast({
      title: '登录状态已失效',
      message: '请重新登录教务在线后再刷新数据',
      type: 'warning'
    });
    navigateTo('login');
    return;
  }
  showToast({
    title: res.success ? '数据已同步' : '部分数据同步失败',
    message: res.message,
    type: res.success ? 'success' : 'warning'
  });
}
</script>
