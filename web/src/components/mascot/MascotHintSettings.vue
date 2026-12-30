<template>
  <UiCard title="理工娘小提示" subtitle="仅根据本机已有功能提示，不读取成绩、不调用 AI">
    <div class="flex items-center justify-between gap-4">
      <div class="min-w-0">
        <p id="mascot-hints-label" class="font-medium text-[var(--md-sys-color-on-surface)]">偶尔显示功能提示</p>
        <p class="text-[13px] mt-1 text-[var(--app-color-on-surface-muted)]">每天最多一条，已看过的提示不再重复。</p>
        <p v-if="hintStorageError" role="status" class="text-[13px] mt-1 text-[var(--app-color-warning)]">浏览器未保存偏好，当前页面不会继续显示提示。</p>
      </div>
      <UiSwitch :modelValue="hintsEnabled" aria-labelledby="mascot-hints-label" @update:modelValue="setHintsEnabled" />
    </div>
  </UiCard>
</template>

<script setup>
import UiCard from '@/components/ui/UiCard.vue';
import UiSwitch from '@/components/ui/UiSwitch.vue';
import { useMascotHintPreference } from '@/composables/useMascotHints.js';
const { enabled: hintsEnabled, setEnabled: setHintsEnabled, storageError: hintStorageError } = useMascotHintPreference();
</script>
