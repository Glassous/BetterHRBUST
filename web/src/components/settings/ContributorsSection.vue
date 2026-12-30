<template>
  <section
    class="pt-3.5 mt-1 border-t border-[var(--app-color-outline-hairline)] space-y-3"
    aria-labelledby="contributors-heading"
  >
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div class="flex items-center gap-2 min-w-0">
        <Icon name="users" custom-class="w-4 h-4 shrink-0 text-[var(--md-sys-color-primary)]" />
        <h4
          id="contributors-heading"
          class="font-semibold text-[14px] text-[var(--md-sys-color-on-surface)]"
        >
          {{ t('contributors.title') }}
        </h4>
        <span
          v-if="status === 'ready'"
          class="px-2 py-0.5 rounded-full text-[11px] font-medium bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)]"
        >
          {{ t('contributors.count', { n: contributors.length }) }}
        </span>
      </div>
      <div class="flex items-center gap-2">
        <span
          v-if="status === 'ready' && fromCache"
          class="px-2 py-0.5 rounded-full text-[11px] text-[var(--app-color-on-surface-muted)] border border-[var(--app-color-outline-hairline)]"
        >
          {{ stale ? t('contributors.cachedStale') : t('contributors.cached') }}
        </span>
        <UiButton
          v-if="status === 'ready' && stale"
          variant="outline"
          size="sm"
          @click="retry"
        >
          {{ t('common.retry') }}
        </UiButton>
      </div>
    </div>

    <p class="text-[12.5px] text-[var(--app-color-on-surface-muted)] leading-relaxed">
      {{ t('contributors.intro') }}
    </p>

    <!-- 加载中骨架 -->
    <div
      v-if="status === 'idle' || status === 'loading'"
      class="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-2.5"
      aria-busy="true"
      :aria-label="t('contributors.loadingAria')"
    >
      <div
        v-for="n in 8"
        :key="n"
        class="flex items-center gap-2.5 min-w-0 p-2.5 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)]"
      >
        <UiSkeleton circle width="2.5rem" height="2.5rem" customClass="shrink-0" />
        <div class="flex-1 min-w-0 space-y-1.5">
          <UiSkeleton width="85%" height="0.7rem" />
          <UiSkeleton width="55%" height="0.6rem" />
        </div>
      </div>
    </div>

    <!-- 无缓存且请求失败 -->
    <div
      v-else-if="status === 'error'"
      class="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-3.5 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)]"
    >
      <div class="flex items-start gap-2 min-w-0">
        <Icon
          name="alert-triangle"
          custom-class="w-4 h-4 shrink-0 mt-0.5 text-[var(--md-sys-color-error)]"
        />
        <div class="min-w-0">
          <div class="font-medium text-[13px] text-[var(--md-sys-color-on-surface)]">
            {{ t('contributors.loadErrorTitle') }}
          </div>
          <div class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5 leading-relaxed">
            {{ t('contributors.loadErrorDesc') }}
          </div>
        </div>
      </div>
      <UiButton variant="outline" size="sm" customClass="shrink-0" @click="retry">{{ t('common.retry') }}</UiButton>
    </div>

    <!-- 贡献者网格 -->
    <template v-else>
      <div
        v-if="contributors.length === 0"
        class="p-3.5 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] text-[12.5px] text-[var(--app-color-on-surface-muted)]"
      >
        {{ t('contributors.empty') }}
      </div>
      <div
        v-else
        class="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-2.5"
      >
        <a
          v-for="contributor in contributors"
          :key="contributor.login"
          :href="contributor.htmlUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="group flex items-center gap-2.5 min-w-0 p-2.5 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] hover:bg-[var(--md-sys-color-surface-container-high)] hover:border-[var(--md-sys-color-outline-variant)] transition-colors"
          :title="t('contributors.githubProfileTitle', { login: contributor.login })"
        >
          <template v-if="!failedAvatars.has(contributor.login)">
            <img
              :src="contributor.avatarUrl"
              :alt="t('contributors.avatarAlt', { login: contributor.login })"
              width="40"
              height="40"
              loading="lazy"
              decoding="async"
              class="w-10 h-10 rounded-full object-cover shrink-0 bg-[var(--md-sys-color-surface-container-high)]"
              @error="onAvatarError(contributor.login, $event)"
            />
          </template>
          <span
            v-else
            aria-hidden="true"
            class="w-10 h-10 rounded-full shrink-0 flex items-center justify-center text-[14px] font-semibold bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]"
          >
            {{ loginInitial(contributor.login) }}
          </span>
          <span class="flex-1 min-w-0">
            <span class="block text-[12.5px] font-semibold text-[var(--md-sys-color-on-surface)] truncate group-hover:text-[var(--md-sys-color-primary)] transition-colors">
              {{ contributor.login }}
            </span>
            <span class="block text-[11px] text-[var(--app-color-on-surface-muted)] truncate mt-0.5">
              {{ t('contributors.contributionsCount', { n: contributor.contributions }) }}
            </span>
          </span>
        </a>
      </div>
    </template>
  </section>
</template>

<script setup>
import { ref, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiSkeleton from '@/components/ui/UiSkeleton.vue';
import { loadContributors } from '@/services/githubContributors.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({
  active: {
    type: Boolean,
    default: true
  }
});

const contributors = ref([]);
const status = ref('idle'); // idle | loading | ready | error
const fromCache = ref(false);
const stale = ref(false);
const failedAvatars = ref(new Set());
let requestSeq = 0;

function loginInitial(login) {
  const text = typeof login === 'string' ? login.trim() : '';
  return text ? text.charAt(0).toUpperCase() : '?';
}

function onAvatarError(login, event) {
  // 解除原生 onerror 并记录失败，模板改为首字母占位，避免图片反复触发错误
  if (event?.currentTarget) event.currentTarget.onerror = null;
  if (failedAvatars.value.has(login)) return;
  const next = new Set(failedAvatars.value);
  next.add(login);
  failedAvatars.value = next;
}

async function load(force = false) {
  if (status.value === 'loading') return;
  const seq = ++requestSeq;
  status.value = 'loading';
  try {
    const result = await loadContributors({ force });
    if (seq !== requestSeq) return;
    contributors.value = Array.isArray(result.contributors) ? result.contributors : [];
    fromCache.value = Boolean(result.fromCache);
    stale.value = Boolean(result.stale);
    status.value = 'ready';
  } catch {
    if (seq !== requestSeq) return;
    status.value = 'error';
  }
}

function retry() {
  load(true);
}

watch(
  () => props.active,
  (isActive) => {
    if (isActive) load();
  },
  { immediate: true }
);
</script>
