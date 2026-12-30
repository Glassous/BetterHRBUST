<script setup>
import PlatformIcon from './PlatformIcon.vue'
import LanguageSwitch from './LanguageSwitch.vue'
import { GITHUB_REPO } from '../links.js'
import { useI18n } from '../composables/useI18n.js'

const { t } = useI18n()
</script>

<template>
  <footer class="relative border-t border-white/10 px-6 py-10">
    <div
      class="mx-auto flex max-w-5xl flex-col items-center justify-between gap-4 text-sm text-white/40 sm:flex-row"
    >
      <p>{{ t('legacy.footerCopyright') }}</p>
      <p class="flex items-center gap-2">
        <PlatformIcon name="shield" class="h-4 w-4 text-brand-300/80" />
        {{ t('legacy.footerPrivacy') }}
      </p>
      <div class="flex items-center gap-4">
        <LanguageSwitch variant="dark" drop-up />
        <a
          :href="GITHUB_REPO"
          target="_blank"
          rel="noopener noreferrer"
          class="inline-flex items-center gap-2 text-white/55 transition-colors hover:text-white"
        >
          <PlatformIcon name="github" class="h-4 w-4" />
          Glassous/BetterHRBUST
        </a>
      </div>
    </div>
  </footer>
</template>
