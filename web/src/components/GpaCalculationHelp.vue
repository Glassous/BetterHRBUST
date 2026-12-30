<template>
  <details class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] max-w-2xl">
    <summary class="cursor-pointer select-none font-medium text-[var(--md-sys-color-primary)] hover:underline underline-offset-4 inline-flex items-center gap-1">{{ t('gpaHelp.summary') }}</summary>
    <div class="mt-3 space-y-2.5 leading-relaxed rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] p-4.5 text-[var(--md-sys-color-on-surface-variant)]">
      <p><strong class="text-[var(--md-sys-color-on-surface)]">{{ t('gpaHelp.scaleTitle') }}</strong>{{ t('gpaHelp.scaleBody') }}</p>
      <p><strong class="text-[var(--md-sys-color-on-surface)]">{{ t('gpaHelp.weightedTitle') }}</strong>{{ t('gpaHelp.weightedBody') }}</p>
      <p><strong class="text-[var(--md-sys-color-on-surface)]">{{ t('gpaHelp.baseTitle') }}</strong>{{ t('gpaHelp.baseBody') }}</p>
      <p><strong class="text-[var(--md-sys-color-on-surface)]">{{ t('gpaHelp.degreeTitle') }}</strong>{{ t('gpaHelp.degreeBody') }}</p>
      <p><strong class="text-[var(--md-sys-color-on-surface)]">{{ t('gpaHelp.exampleTitle') }}</strong>{{ t('gpaHelp.exampleBody') }}</p>
      <p><strong class="text-[var(--md-sys-color-on-surface)]">{{ t('gpaHelp.makeupTitle') }}</strong>{{ t('gpaHelp.makeupBody') }}</p>
      <p><strong class="text-[var(--md-sys-color-on-surface)]">{{ t('gpaHelp.colorTitle') }}</strong>{{ t('gpaHelp.colorBody') }}</p>
    </div>
  </details>
</template>

<script setup>
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
</script>
