<template>
  <div class="space-y-6">
    <UiCard
      :title="t('native.title')"
      :subtitle="t('native.subtitle')"
    >
      <p class="text-[12.5px] leading-6 text-[var(--app-color-on-surface-muted)]">
        {{ t('native.intro') }}
      </p>
    </UiCard>

    <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
      <a
        v-for="entry in entries"
        :key="entry.moduleId"
        :href="entryUrl(entry.moduleId)"
        target="_blank"
        rel="noopener noreferrer"
        class="native-card group cursor-pointer"
      >
        <span class="native-card__icon">
          <Icon :name="entry.icon" customClass="w-5 h-5" />
        </span>
        <span class="min-w-0 flex-1">
          <span class="flex items-center gap-2">
            <span class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ entry.name }}</span>
            <UiBadge variant="outline" size="sm">{{ t('common.officialPortal') }}</UiBadge>
          </span>
          <span class="mt-1 block text-[13px] leading-5 text-[var(--md-sys-color-on-surface-variant)]">{{ entry.description }}</span>
          <span class="mt-1.5 block text-[12px] leading-5 text-[var(--app-color-on-surface-muted)]">{{ entry.note }}</span>
        </span>
        <Icon
          name="external-link"
          customClass="w-4 h-4 shrink-0 text-[var(--app-color-on-surface-muted)] group-hover:text-[var(--md-sys-color-primary)] transition-colors"
        />
      </a>
    </div>

    <UiCard :title="t('native.noteTitle')" :subtitle="t('native.noteSubtitle')">
      <ul class="space-y-2.5 text-[13px] leading-6 text-[var(--md-sys-color-on-surface-variant)]">
        <li class="flex gap-2">
          <span class="text-[var(--md-sys-color-primary)]">·</span>
          {{ t('native.reason1') }}
        </li>
        <li class="flex gap-2">
          <span class="text-[var(--md-sys-color-primary)]">·</span>
          {{ t('native.reason2') }}
        </li>
        <li class="flex gap-2">
          <span class="text-[var(--md-sys-color-primary)]">·</span>
          {{ t('native.reason3Before') }} <code class="px-1 py-0.5 rounded bg-[var(--md-sys-color-surface-container-high)] text-[12px]">accessModule.do?moduleId=…</code>{{ t('native.reason3After') }}
        </li>
      </ul>
    </UiCard>

  </div>
</template>

<script setup>
import UiCard from '@/components/ui/UiCard.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import { NATIVE_ENTRIES, nativeEntryUrl } from '@/services/portal/columns.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const entries = NATIVE_ENTRIES;

function entryUrl(moduleId) {
  return nativeEntryUrl(moduleId);
}
</script>

<style scoped>
.native-card {
  display: flex;
  align-items: flex-start;
  gap: 0.9rem;
  padding: 1.1rem 1.15rem;
  border-radius: var(--md-sys-shape-corner-extra-large);
  border: 1px solid var(--app-color-outline-hairline);
  background: var(--md-sys-color-surface-container-low);
  transition: border-color 160ms ease, background 160ms ease, transform 160ms ease;
}

.native-card:hover {
  border-color: color-mix(in srgb, var(--md-sys-color-primary) 35%, var(--app-color-outline-hairline));
  background: color-mix(in srgb, var(--md-sys-color-primary-container) 26%, var(--md-sys-color-surface-container-low));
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
  color: var(--md-sys-color-on-primary-container);
  background: color-mix(in srgb, var(--md-sys-color-primary) 16%, transparent);
}
</style>
