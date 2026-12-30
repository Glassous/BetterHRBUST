<template>
  <UiCard :title="t('mascot.hintTitle')" :subtitle="t('mascot.hintSubtitle')">
    <div class="flex items-center justify-between gap-4">
      <div class="min-w-0">
        <p id="mascot-hints-label" class="font-medium text-[var(--md-sys-color-on-surface)]">{{ t('mascot.toggleLabel') }}</p>
        <p class="text-[13px] mt-1 text-[var(--app-color-on-surface-muted)]">{{ t('mascot.toggleDesc') }}</p>
        <p v-if="hintStorageError" role="status" class="text-[13px] mt-1 text-[var(--app-color-warning)]">{{ t('mascot.storageError') }}</p>
      </div>
      <UiSwitch :modelValue="hintsEnabled" aria-labelledby="mascot-hints-label" @update:modelValue="setHintsEnabled" />
    </div>
  </UiCard>
</template>

<script setup>
import UiCard from '@/components/ui/UiCard.vue';
import UiSwitch from '@/components/ui/UiSwitch.vue';
import { useMascotHintPreference } from '@/composables/useMascotHints.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
const { enabled: hintsEnabled, setEnabled: setHintsEnabled, storageError: hintStorageError } = useMascotHintPreference();
</script>
