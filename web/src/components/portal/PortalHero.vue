<template>
  <section class="portal-hero relative overflow-hidden rounded-[var(--shape-xxl)] px-6 py-7 sm:px-9 sm:py-9">
    <div class="portal-hero__grid" aria-hidden="true" />
    <div class="portal-hero__glow portal-hero__glow--a" aria-hidden="true" />
    <div class="portal-hero__glow portal-hero__glow--b" aria-hidden="true" />

    <div class="relative flex flex-col gap-7 lg:flex-row lg:items-end lg:justify-between">
      <div class="min-w-0 max-w-2xl">
        <UiBadge variant="outline" size="sm" custom-class="!bg-white/45 !text-[var(--ink-secondary)] backdrop-blur">
          公开信息 · 无需登录
        </UiBadge>

        <h1 class="mt-4 text-[26px] sm:text-[34px] leading-[1.18] font-semibold tracking-tight text-[var(--ink-primary)]">
          教务处门户
          <span class="block text-[15px] sm:text-[16px] font-normal text-[var(--ink-secondary)] mt-2">
            公告、新闻、资料下载与教学制度，全部来自教务处官网，未登录也能直接查看。
          </span>
        </h1>

        <div class="mt-6 flex flex-col sm:flex-row gap-2.5 sm:items-center">
          <UiInput
            v-model="keyword"
            size="md"
            clearable
            placeholder="搜索教务公告，例如：选课、考试、学籍"
            custom-class="!bg-white/70 !backdrop-blur min-h-[46px]"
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
          <button
            v-for="chip in chips"
            :key="chip.key"
            type="button"
            class="portal-chip"
            @click="$emit('quick', chip.key)"
          >
            <Icon :name="chip.icon" customClass="w-3.5 h-3.5" />
            {{ chip.label }}
          </button>
        </div>
      </div>

      <div class="shrink-0 flex flex-col gap-3 lg:items-end">
        <div class="flex items-center gap-2 text-[12.5px] text-[var(--ink-secondary)]">
          <span class="inline-flex items-center gap-1.5">
            <Icon name="clock" customClass="w-3.5 h-3.5" />
            更新于 {{ updatedText }}
          </span>
          <button
            type="button"
            class="portal-chip !py-1 !px-2.5"
            :disabled="refreshing"
            @click="$emit('refresh')"
          >
            <Icon name="refresh" customClass="w-3.5 h-3.5" :class="{ 'animate-spin': refreshing }" />
            刷新
          </button>
        </div>

        <div class="portal-login-card">
          <template v-if="isLoggedIn">
            <p class="text-[13px] font-medium text-[var(--ink-primary)]">教务已登录</p>
            <p class="mt-1 text-[12.5px] leading-5 text-[var(--ink-secondary)]">
              成绩、课表、考试与选课入口都在左侧导航。
            </p>
          </template>
          <template v-else>
            <p class="text-[13px] font-medium text-[var(--ink-primary)]">登录后使用完整功能</p>
            <p class="mt-1 text-[12.5px] leading-5 text-[var(--ink-secondary)]">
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
import UiBadge from '@/components/ui/UiBadge.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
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
.portal-hero {
  background:
    radial-gradient(120% 120% at 12% 0%, color-mix(in srgb, var(--md-primary) 22%, transparent) 0%, transparent 55%),
    linear-gradient(135deg, var(--md-primary-container), var(--md-tertiary-container));
  border: 1px solid color-mix(in srgb, var(--md-primary) 14%, transparent);
}

.portal-hero__grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(to right, color-mix(in srgb, var(--ink-primary) 6%, transparent) 1px, transparent 1px),
    linear-gradient(to bottom, color-mix(in srgb, var(--ink-primary) 6%, transparent) 1px, transparent 1px);
  background-size: 34px 34px;
  mask-image: radial-gradient(80% 80% at 30% 20%, #000 0%, transparent 78%);
  opacity: 0.55;
}

.portal-hero__glow {
  position: absolute;
  border-radius: 9999px;
  filter: blur(46px);
  opacity: 0.5;
  pointer-events: none;
}

.portal-hero__glow--a {
  width: 220px;
  height: 220px;
  right: -60px;
  top: -80px;
  background: color-mix(in srgb, var(--md-primary) 42%, transparent);
}

.portal-hero__glow--b {
  width: 180px;
  height: 180px;
  right: 120px;
  bottom: -110px;
  background: color-mix(in srgb, var(--md-tertiary) 40%, transparent);
}

.portal-chip {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.4rem 0.75rem;
  border-radius: 9999px;
  border: 1px solid color-mix(in srgb, var(--ink-primary) 12%, transparent);
  background: color-mix(in srgb, var(--bg-surface) 62%, transparent);
  color: var(--ink-secondary);
  font-size: 12.5px;
  cursor: pointer;
  transition: background 160ms ease, color 160ms ease, transform 160ms ease;
}

.portal-chip:hover {
  background: var(--bg-surface);
  color: var(--ink-primary);
  transform: translateY(-1px);
}

.portal-chip:disabled {
  opacity: 0.6;
  cursor: default;
  transform: none;
}

.portal-login-card {
  width: 100%;
  max-width: 280px;
  padding: 0.9rem 1rem;
  border-radius: var(--shape-lg);
  border: 1px solid color-mix(in srgb, var(--ink-primary) 10%, transparent);
  background: color-mix(in srgb, var(--bg-surface) 72%, transparent);
  backdrop-filter: blur(10px);
}
</style>
