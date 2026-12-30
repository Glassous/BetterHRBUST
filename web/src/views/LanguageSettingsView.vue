<template>
  <div class="space-y-6 max-w-4xl">
    <div>
      <UiButton
        variant="outline"
        size="sm"
        @click="$emit('navigate', 'settings')"
      >
        <template #prefix>
          <Icon name="chevron-left" customClass="w-4 h-4 shrink-0" />
        </template>
        {{ t('common.back') }}
      </UiButton>
    </div>

    <UiCard :title="t('settings.language')" :subtitle="t('settings.languageHint')">
      <div
        role="radiogroup"
        :aria-label="t('language.selectAria')"
        class="space-y-2"
      >
        <button
          v-for="opt in languageOptions"
          :key="opt.value"
          type="button"
          role="radio"
          :aria-checked="preference === opt.value"
          :class="[
            'w-full flex items-center justify-between gap-3 px-4 py-3.5 rounded-[var(--md-sys-shape-corner-medium)] border text-left transition-[border-color,background-color] duration-150 cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--md-sys-color-primary)]',
            preference === opt.value
              ? 'border-[var(--md-sys-color-primary)] bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'
              : 'border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-high)] hover:border-[var(--md-sys-color-outline-variant)]'
          ]"
          @click="setPreference(opt.value)"
        >
          <span class="text-[15px] font-medium truncate">{{ opt.label }}</span>
          <span
            :class="[
              'w-5 h-5 rounded-full border-2 flex items-center justify-center shrink-0 transition-colors duration-150',
              preference === opt.value
                ? 'border-[var(--md-sys-color-primary)] bg-[var(--md-sys-color-primary)] text-[var(--md-sys-color-on-primary)]'
                : 'border-[var(--md-sys-color-outline-variant)]'
            ]"
            aria-hidden="true"
          >
            <Icon v-if="preference === opt.value" name="check" customClass="w-3.5 h-3.5" />
          </span>
        </button>
      </div>
    </UiCard>
  </div>
</template>

<script setup>
import UiButton from '@/components/ui/UiButton.vue';
import UiCard from '@/components/ui/UiCard.vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

defineEmits(['navigate']);

const { t, preference, setPreference, languageOptions } = useI18n();
</script>
