<template>
  <header
    class="h-16 px-4 sm:px-6 z-20 bg-[var(--md-sys-color-surface)] flex items-center justify-between gap-3 transition-colors duration-200"
  >
    <!-- 左侧：侧栏折叠 + 当前页面与周次定位 -->
    <div class="flex items-center gap-3 min-w-0">
      <UiTooltip :text="isCollapsed ? '展开侧边栏' : '折叠侧边栏'">
        <UiIconButton
          variant="standard"
          size="small"
          :aria-label="isCollapsed ? '展开侧边栏' : '折叠侧边栏'"
          @click="$emit('toggle-sidebar')"
        >
          <Icon :name="isCollapsed ? 'expand' : 'collapse'" customClass="w-[18px] h-[18px]" />
        </UiIconButton>
      </UiTooltip>

      <div class="flex items-center gap-2.5 min-w-0">
        <h1 class="m3-top-app-bar-title truncate">
          {{ activeTitle }}
        </h1>
        <span
          class="m3-top-app-bar-week hidden sm:inline-flex items-center gap-1.5 px-3 py-1 rounded-[var(--md-sys-shape-corner-full)] num-tabular shrink-0 transition-colors"
          :class="isSchoolHoliday
            ? 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]'
            : 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'"
        >
          {{ isSchoolHoliday ? '假期中' : `第 ${currentWeek} 周` }}
        </span>
      </div>
    </div>

    <!-- 右侧操作区：会话提示 + 手动同步 + 主题切换 -->
    <div class="flex items-center gap-2 shrink-0">
      <div
        v-if="shouldShowSessionBanner"
        class="flex items-center gap-1.5 pl-3 pr-1 py-1 rounded-[var(--md-sys-shape-corner-full)] bg-[var(--app-color-warning-container)] text-[var(--app-color-warning)]"
      >
        <span class="w-1.5 h-1.5 rounded-full bg-[var(--app-color-warning)] shrink-0" />
        <span class="m3-top-app-bar-week hidden sm:inline">会话已失效</span>
        <button
          type="button"
          class="m3-top-app-bar-week hidden sm:inline-block px-2 py-0.5 rounded-[var(--md-sys-shape-corner-full)] cursor-pointer transition-colors hover:bg-[var(--app-color-warning-border)]"
          @click="dismissSessionPrompt"
        >
          忽略
        </button>
        <button
          type="button"
          class="m3-top-app-bar-week px-2.5 py-1 rounded-[var(--md-sys-shape-corner-full)] bg-[var(--app-color-warning)] text-white cursor-pointer transition-opacity hover:opacity-90"
          @click="openLoginModal"
        >
          重登
        </button>
      </div>

      <!-- 数据刷新：登录后教务数据不再自动获取，仅此处手动触发全量同步 -->
      <template v-if="isLoggedIn || isSessionExpired">
        <UiIconButton
          class="sm:hidden"
          variant="tonal"
          size="small"
          :disabled="syncing"
          aria-label="同步数据"
          :title="`手动刷新教务数据（上次同步：${lastSyncText}）`"
          @click="handleRefresh"
        >
          <UiLoadingIndicator v-if="syncing" size="sm" label="同步中" />
          <Icon v-else name="refresh" customClass="w-4 h-4" />
        </UiIconButton>

        <UiButton
          class="max-sm:hidden"
          variant="tonal"
          size="small"
          :loading="syncing"
          :title="`手动刷新教务数据（上次同步：${lastSyncText}）`"
          @click="handleRefresh"
        >
          <template #prefix>
            <Icon v-if="!syncing" name="refresh" customClass="w-4 h-4 shrink-0" />
          </template>
          {{ syncing ? '同步中' : '同步数据' }}
        </UiButton>
      </template>

      <!-- 手机 / 平板：AI 入口放在顶栏（宽屏使用侧栏底部入口） -->
      <UiIconButton
        class="lg:hidden overflow-hidden"
        variant="standard"
        size="small"
        data-bth-mascot-trigger
        :aria-label="aiOpen ? '关闭 AI 对话' : '打开 AI 对话'"
        :title="aiOpen ? '关闭 AI 对话 (Ctrl+J)' : '打开 AI 对话 (Ctrl+J)'"
        :customClass="aiOpen ? 'ring-2 ring-[var(--md-sys-color-primary)] ring-offset-2 ring-offset-[var(--md-sys-color-surface)]' : ''"
        @click="toggleAi"
      >
        <img :src="aiCopilotUrl" alt="" class="w-full h-full object-cover" />
      </UiIconButton>

      <UiTooltip :text="isDark ? '切换浅色模式' : '切换深色模式'">
        <UiIconButton
          variant="standard"
          size="small"
          :aria-label="isDark ? '切换浅色模式' : '切换深色模式'"
          customClass="group"
          @click="toggleTheme"
        >
          <Icon
            :name="isDark ? 'sun' : 'moon'"
            customClass="w-[18px] h-[18px] transition-transform duration-300 group-hover:rotate-45"
          />
        </UiIconButton>
      </UiTooltip>
    </div>
  </header>
</template>

<script setup>
import { computed } from 'vue';
import { useTheme } from '@/composables/useTheme.js';
import Icon from '@/components/icons/Icon.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiIconButton from '@/components/ui/UiIconButton.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiTooltip from '@/components/ui/UiTooltip.vue';
import { useSession } from '@/composables/useSession.js';
import { useAiChat } from '@/composables/useAiChat.js';
import { useManualRefresh } from '@/composables/useManualRefresh.js';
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
  openLoginModal
} = useSession();
const { syncing, lastSyncText, refresh } = useManualRefresh();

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

function handleRefresh() {
  return refresh();
}
</script>

<style scoped>
.m3-top-app-bar-title {
  font-family: var(--md-sys-typescale-font-brand);
  font-size: var(--md-sys-typescale-title-large-size);
  line-height: var(--md-sys-typescale-title-large-line-height);
  font-weight: var(--md-sys-typescale-title-large-emphasized-weight);
  letter-spacing: var(--md-sys-typescale-title-large-tracking);
  color: var(--md-sys-color-on-surface);
}

.m3-top-app-bar-week {
  font-size: var(--md-sys-typescale-label-large-size);
  line-height: var(--md-sys-typescale-label-large-line-height);
  font-weight: var(--md-sys-typescale-label-large-emphasized-weight);
  letter-spacing: var(--md-sys-typescale-label-large-tracking);
}
</style>
