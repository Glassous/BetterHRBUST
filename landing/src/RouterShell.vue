<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import ReleasePage from './ReleasePage.vue'
import IosDocsPage from './components/IosDocsPage.vue'
import { IOS_DOCS_HASH } from './links.js'
import { fetchLatestReleaseInfo } from './release-service.js'

const hash = ref(typeof window !== 'undefined' ? window.location.hash : '')
const dark = ref(false)
const release = ref(null)
const releaseSource = ref('loading')

const isIosDocs = computed(() => hash.value.startsWith(IOS_DOCS_HASH))

function syncHash() {
  const prevIsDocs = isIosDocs.value
  hash.value = window.location.hash
  if (isIosDocs.value !== prevIsDocs) {
    window.scrollTo({ top: 0, behavior: 'auto' })
  }
}

function toggleTheme() {
  dark.value = !dark.value
  document.documentElement.dataset.theme = dark.value ? 'dark' : 'light'
  try {
    localStorage.setItem('betterhrbust-site-theme', dark.value ? 'dark' : 'light')
  } catch {}
}

onMounted(async () => {
  try {
    dark.value = localStorage.getItem('betterhrbust-site-theme') === 'dark'
    document.documentElement.dataset.theme = dark.value ? 'dark' : 'light'
  } catch {}
  window.addEventListener('hashchange', syncHash)

  try {
    const result = await fetchLatestReleaseInfo()
    if (result?.release) {
      release.value = result.release
      releaseSource.value = result.source
    } else {
      releaseSource.value = 'fallback'
    }
  } catch {
    releaseSource.value = 'fallback'
  }
})

onUnmounted(() => {
  window.removeEventListener('hashchange', syncHash)
})
</script>

<template>
  <IosDocsPage
    v-if="isIosDocs"
    :dark="dark"
    :release="release"
    :release-source="releaseSource"
    @toggle-theme="toggleTheme"
  />
  <ReleasePage
    v-else
    :dark="dark"
    :release="release"
    :release-source="releaseSource"
    @toggle-theme="toggleTheme"
  />
</template>
