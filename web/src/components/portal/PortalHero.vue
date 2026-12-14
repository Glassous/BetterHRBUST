<template>
  <section class="portal-hero relative overflow-hidden rounded-[var(--md-sys-shape-corner-extra-large-increased)] bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] px-6 py-7 sm:px-9 sm:py-9">
    <!-- MD3E 有机几何角落底纹（实色低透明，无玻璃模糊） -->
    <div class="pointer-events-none absolute -right-12 -top-12 w-56 h-56 text-[var(--md-sys-color-primary)] opacity-[0.12] select-none" aria-hidden="true">
      <UiOrganicShape name="soft-burst" />
    </div>
    <div class="pointer-events-none absolute right-24 -bottom-16 w-44 h-44 text-[var(--md-sys-color-tertiary)] opacity-[0.10] select-none" aria-hidden="true">
      <UiOrganicShape name="cookie" />
    </div>

    <div class="relative z-10 flex flex-col gap-7 lg:flex-row lg:items-end lg:justify-between">
      <div class="min-w-0 max-w-2xl">
        <span class="inline-flex items-center px-3 py-1 rounded-full text-[12px] font-semibold bg-[var(--app-color-card-surface)] text-[var(--md-sys-color-primary)]">
          公开信息 · 无需登录
        </span>

        <h1 class="mt-4 text-[26px] sm:text-[34px] leading-[1.18] font-bold tracking-tight">
          教务处门户
          <span class="block text-[15px] sm:text-[16px] font-normal opacity-80 mt-2">
            公告、新闻、资料下载与教学制度，全部来自教务处官网，未登录也能直接查看。
          </span>
        </h1>

        <div class="mt-6 flex flex-col sm:flex-row gap-2.5 sm:items-center">
          <UiInput
            v-model="keyword"
            size="md"
            clearable
            placeholder="搜索教务公告，例如：选课、考试、学籍"
            custom-class="!bg-[var(--app-color-card-surface)] min-h-[46px]"
            @enter="submit"
          >
            <template #prefix>
              <Icon name="search" customClass="w-4 h-4" />
            </template>
          </UiInput>
          <UiButton :loading="searching" custom-class="shrink-0 min-h-[46px]" @click="submit">
            搜索公告
          </UiButton>
        </div>

        <div class="mt-4 flex flex-wrap items-center gap-2">
          <UiChip
            v-for="chip in chips"
            :key="chip.key"
            variant="suggestion"
            @click="$emit('quick', chip.key)"
          >
            <template #icon>
              <Icon :name="chip.icon" customClass="w-3.5 h-3.5" />
            </template>
            {{ chip.label }}
          </UiChip>
        </div>
      </div>

      <div class="shrink-0 flex flex-col gap-3 lg:items-end">
        <div class="flex items-center gap-2 text-[12.5px] opacity-85">
          <span class="inline-flex items-center gap-1.5">
            <Icon name="clock" customClass="w-3.5 h-3.5" />
            更新于 {{ updatedText }}
          </span>
          <UiChip
            variant="assist"
            :disabled="refreshing"
            @click="$emit('refresh')"
          >
            <template #icon>
              <UiLoadingIndicator v-if="refreshing" size="sm" label="刷新中" />
              <Icon v-else name="refresh" customClass="w-3.5 h-3.5" />
            </template>
            刷新
          </UiChip>
        </div>

        <div class="portal-login-card">
          <template v-if="isLoggedIn">
            <p class="text-[13px] font-semibold text-[var(--md-sys-color-on-surface)]">教务已登录</p>
            <p class="mt-1 text-[12.5px] leading-5 text-[var(--md-sys-color-on-surface-variant)]">
              成绩、课表、考试与选课入口都在左侧导航。
            </p>
          </template>
          <template v-else>
            <p class="text-[13px] font-semibold text-[var(--md-sys-color-on-surface)]">登录后使用完整功能</p>
            <p class="mt-1 text-[12.5px] leading-5 text-[var(--md-sys-color-on-surface-variant)]">
              门户免登录；成绩、课表、空教室与选课需要教务账号。
            </p>
            <UiButton size="sm" custom-class="mt-3" @click="$emit('login')">去登录</UiButton>
          </template>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { ref } from 'vue';
import UiOrganicShape from '@/components/ui/UiOrganicShape.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiChip from '@/components/ui/UiChip.vue';
import Icon from '@/components/icons/Icon.vue';

defineProps({
  updatedText: { type: String, default: '尚未更新' },
  isLoggedIn: { type: Boolean, default: false },
  searching: { type: Boolean, default: false },
  refreshing: { type: Boolean, default: false }
});

const emit = defineEmits(['search', 'quick', 'refresh', 'login']);
const keyword = ref('');

const chips = [
  { key: 'notices', label: '教务公告', icon: 'notice' },
  { key: 'downloads', label: '资料下载', icon: 'download' },
  { key: 'useful', label: '校历与作息', icon: 'calendar' }
];

function submit() {
  emit('search', keyword.value);
}
</script>

<style scoped>
.portal-login-card {
  width: 100%;
  max-width: 280px;
  padding: 1rem 1.15rem;
  border-radius: var(--app-shape-bento);
  background: var(--app-color-card-surface);
  color: var(--md-sys-color-on-surface);
}
</style>
