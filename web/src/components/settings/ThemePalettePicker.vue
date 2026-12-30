<template>
  <fieldset class="min-w-0 border-0 p-0 m-0">
    <legend class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('settings.paletteTitle') }}</legend>
    <p class="text-[13px] leading-relaxed text-[var(--app-color-on-surface-muted)] mt-1 mb-3">
      {{ t('settings.paletteDesc') }}
    </p>
    <div class="palette-options">
      <label v-for="item in THEME_PALETTES" :key="item.id" class="block cursor-pointer min-w-0">
        <input
          class="sr-only peer"
          type="radio"
          name="bth-theme-palette"
          :value="item.id"
          :checked="palette === item.id"
          @change="setPalette(item.id)"
        />
        <div
          :class="[
            'h-full min-w-0 p-2.5 rounded-[var(--md-sys-shape-corner-large)] border transition-[border-color,background-color] duration-150 motion-reduce:transition-none peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-[var(--md-sys-color-primary)]',
            palette === item.id
              ? 'border-[var(--md-sys-color-primary)] bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'
              : 'border-[var(--md-sys-color-outline-variant)] bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface)] hover:border-[var(--md-sys-color-outline)]'
          ]"
        >
          <div class="flex items-center gap-1.5 h-12 px-2 rounded-[var(--md-sys-shape-corner-medium)]" aria-hidden="true" :style="{backgroundColor:colors(item)[2]}">
            <span class="h-8 w-8 rounded-full shrink-0" :style="{backgroundColor:colors(item)[0]}" />
            <span class="flex-1 h-7 rounded-[var(--md-sys-shape-corner-medium)]" :style="{backgroundColor:colors(item)[1]}" />
          </div>
          <div class="flex items-center justify-between gap-1 mt-2.5 min-h-6">
            <span class="text-[13px] font-semibold">{{ t('settings.paletteNames.' + item.id) }}<span v-if="item.id === 'default'" class="sr-only">{{ t('settings.paletteDefaultSuffix') }}</span></span>
            <Icon v-if="palette === item.id" name="check" custom-class="w-4 h-4 shrink-0" aria-hidden="true" />
          </div>
        </div>
      </label>
    </div>
    <p v-if="paletteSaveFailed" role="status" class="mt-2 text-[12px] text-[var(--app-color-warning)]">
      {{ t('settings.paletteSaveFailed') }}
    </p>
  </fieldset>
</template>

<script setup>
import Icon from '@/components/icons/Icon.vue';
import { THEME_PALETTES } from '@/data/themePalettes.js';
import { usePalette } from '@/composables/usePalette.js';
import { useTheme } from '@/composables/useTheme.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const { palette, setPalette, paletteSaveFailed } = usePalette();
const { isDark } = useTheme();
const colors = item => isDark.value ? item.dark : item.light;
</script>

<style scoped>
.palette-options {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 132px), 1fr));
  gap: 10px;
}
</style>
