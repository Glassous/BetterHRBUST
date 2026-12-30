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
          {{ t('portalHero.publicBadge') }}
        </span>

        <h1 class="mt-4 text-[26px] sm:text-[34px] leading-[1.18] font-bold tracking-tight">
          {{ t('portal.title') }}
          <span class="block text-[15px] sm:text-[16px] font-normal opacity-80 mt-2">
            {{ t('portalHero.subtitle') }}
          </span>
        </h1>

        <div class="mt-6 flex flex-col sm:flex-row gap-2.5 sm:items-center">
          <UiInput
            v-model="keyword"
            size="md"
            clearable
            :placeholder="t('portalHero.searchPlaceholder')"
            custom-class="!bg-[var(--app-color-card-surface)] min-h-[46px]"
            @enter="submit"
          >
            <template #prefix>
              <Icon name="search" customClass="w-4 h-4" />
            </template>
          </UiInput>
          <UiButton :loading="searching" custom-class="shrink-0 min-h-[46px]" @click="submit">
            {{ t('portalHero.searchBtn') }}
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
            {{ t('portalHero.updatedAt', { text: updatedText || t('portalHero.notUpdated') }) }}
          </span>
          <UiChip
            variant="assist"
            :disabled="refreshing"
            @click="$emit('refresh')"
          >
            <template #icon>
              <UiLoadingIndicator v-if="refreshing" size="sm" :label="t('common.refreshing')" />
              <Icon v-else name="refresh" customClass="w-3.5 h-3.5" />
            </template>
            {{ t('common.refresh') }}
          </UiChip>
        </div>

        <div class="portal-login-card">
          <template v-if="isLoggedIn">
            <p class="text-[13px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('portalHero.loggedInTitle') }}</p>
            <p class="mt-1 text-[12.5px] leading-5 text-[var(--md-sys-color-on-surface-variant)]">
              {{ t('portalHero.loggedInDesc') }}
            </p>
          </template>
          <template v-else>
            <p class="text-[13px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('portalHero.guestTitle') }}</p>
            <p class="mt-1 text-[12.5px] leading-5 text-[var(--md-sys-color-on-surface-variant)]">
              {{ t('portalHero.guestDesc') }}
            </p>
            <UiButton size="sm" custom-class="mt-3" @click="$emit('login')">{{ t('common.goLogin') }}</UiButton>
          </template>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue';
import UiOrganicShape from '@/components/ui/UiOrganicShape.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiChip from '@/components/ui/UiChip.vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

defineProps({
  updatedText: { type: String, default: '' },
  isLoggedIn: { type: Boolean, default: false },
  searching: { type: Boolean, default: false },
  refreshing: { type: Boolean, default: false }
});

const emit = defineEmits(['search', 'quick', 'refresh', 'login']);
const keyword = ref('');

const chips = computed(() => [
  { key: 'notices', label: t('portal.notices'), icon: 'notice' },
  { key: 'downloads', label: t('portal.downloadsTitle'), icon: 'download' },
  { key: 'useful', label: t('portalHero.chipCalendar'), icon: 'calendar' }
]);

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
