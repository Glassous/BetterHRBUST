<template>
  <div class="space-y-6">
    <UiCard
      title="教务原生功能"
      subtitle="选课、等级考试报名、重修报名与修改密码都在教务原站完成"
    >
      <p class="text-[12.5px] leading-6 text-[var(--ink-muted)]">
        这些操作会真实改动教务数据，本应用只提供入口，不代提交。进入后由教务系统判断当前是否开放，
        非窗口期会提示「现在不能选课」等说明。未登录时会先要求登录教务账号。
      </p>
    </UiCard>

    <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
      <a
        v-for="entry in entries"
        :key="entry.moduleId"
        :href="entryUrl(entry.moduleId)"
        :target="useInAppContainer ? undefined : '_blank'"
        :rel="useInAppContainer ? undefined : 'noopener noreferrer'"
        class="native-card group cursor-pointer"
        @click="onEntryClick($event, entry)"
      >
        <span class="native-card__icon">
          <Icon :name="entry.icon" customClass="w-5 h-5" />
        </span>
        <span class="min-w-0 flex-1">
          <span class="flex items-center gap-2">
            <span class="text-[15px] font-semibold text-[var(--ink-primary)]">{{ entry.name }}</span>
            <UiBadge variant="outline" size="sm">教务原站</UiBadge>
          </span>
          <span class="mt-1 block text-[13px] leading-5 text-[var(--ink-secondary)]">{{ entry.description }}</span>
          <span class="mt-1.5 block text-[12px] leading-5 text-[var(--ink-muted)]">{{ entry.note }}</span>
        </span>
        <Icon
          name="external-link"
          customClass="w-4 h-4 shrink-0 text-[var(--ink-muted)] group-hover:text-[var(--accent)] transition-colors"
        />
      </a>
    </div>

    <UiCard title="说明" subtitle="为什么这些功能不在应用内实现">
      <ul class="space-y-2.5 text-[13px] leading-6 text-[var(--ink-secondary)]">
        <li class="flex gap-2">
          <span class="text-[var(--accent)]">·</span>
          选课与报名涉及名额、冲突校验、审批流，规则由教务实时判定，客户端复制一份容易产生不一致。
        </li>
        <li class="flex gap-2">
          <span class="text-[var(--accent)]">·</span>
          修改密码会改变账号凭证，统一在教务原站完成，避免凭据经过额外链路。
        </li>
        <li class="flex gap-2">
          <span class="text-[var(--accent)]">·</span>
          入口固定跳到 <code class="px-1 py-0.5 rounded bg-[var(--md-surface-container-high)] text-[12px]">accessModule.do?moduleId=…</code>，
          由教务决定最终落点，避免业务页改版后链接失效。
        </li>
      </ul>
    </UiCard>

    <NativeWebModal
      v-model="modalOpen"
      :url="modalUrl"
      :title="modalTitle"
    />
  </div>
</template>

<script setup>
import { ref } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import NativeWebModal from '@/components/common/NativeWebModal.vue';
import { NATIVE_ENTRIES, nativeEntryUrl } from '@/services/portal/columns.js';
import { isDesktopApp } from '@/utils/platform.js';

const entries = NATIVE_ENTRIES;
const useInAppContainer = isDesktopApp;

const modalOpen = ref(false);
const modalUrl = ref('');
const modalTitle = ref('');

function entryUrl(moduleId) {
  return nativeEntryUrl(moduleId);
}

function onEntryClick(event, entry) {
  if (!useInAppContainer) return;
  event.preventDefault();
  modalUrl.value = entryUrl(entry.moduleId);
  modalTitle.value = entry.name;
  modalOpen.value = true;
}
</script>

<style scoped>
.native-card {
  display: flex;
  align-items: flex-start;
  gap: 0.9rem;
  padding: 1.1rem 1.15rem;
  border-radius: var(--shape-xl);
  border: 1px solid var(--border-hairline);
  background: var(--md-surface-container-low);
  transition: border-color 160ms ease, background 160ms ease, transform 160ms ease;
}

.native-card:hover {
  border-color: color-mix(in srgb, var(--md-primary) 35%, var(--border-hairline));
  background: color-mix(in srgb, var(--md-primary-container) 26%, var(--md-surface-container-low));
  transform: translateY(-1px);
}

.native-card__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 12px;
  flex-shrink: 0;
  color: var(--md-on-primary-container);
  background: color-mix(in srgb, var(--md-primary) 16%, transparent);
}
</style>
