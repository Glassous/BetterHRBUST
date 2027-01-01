<script setup>
import { computed } from 'vue'
import LanguageSwitch from './LanguageSwitch.vue'
import {
  GITHUB_REPO,
  RELEASES
} from '../links.js'
import { releaseAsset, releasePageUrl } from '../release-service.js'
import { useI18n } from '../composables/useI18n.js'

const props = defineProps({
  dark: { type: Boolean, default: false },
  release: { type: Object, default: null },
  releaseSource: { type: String, default: 'fallback' }
})

const emit = defineEmits(['toggle-theme'])
const { t } = useI18n()

const logo = `${import.meta.env.BASE_URL}BetterHRBUST.png`
const asset = (name) => `${import.meta.env.BASE_URL}${name}`

const ipaAsset = computed(() => releaseAsset(props.release, /-ios-unsigned\.ipa$/i))
const displayVersion = computed(() => props.release?.tag_name || t('iosDocs.unverified'))
const releaseHref = computed(() => releasePageUrl(props.release))
const ipaDownloadUrl = computed(() => ipaAsset.value?.browser_download_url || releaseHref.value)
const ipaStatus = computed(() => {
  if (!props.release) {
    return props.releaseSource === 'loading' ? t('iosDocs.statusLoading') : t('iosDocs.statusUnavailable')
  }
  const stale = props.release.stale ? t('iosDocs.statusStaleSuffix') : ''
  if (!ipaAsset.value) {
    return t('iosDocs.statusNoIpa', { version: displayVersion.value, stale })
  }
  const channel =
    props.releaseSource === 'mirror' && ipaAsset.value.mirrored
      ? t('iosDocs.statusMirror')
      : t('iosDocs.statusGithub')
  return `${displayVersion.value} · ${channel}${stale}`
})

const steps = computed(() => t('iosDocs.steps'))
const faqs = computed(() => t('iosDocs.faqs'))
</script>

<template>
  <a class="skip-link" href="#docs-main">{{ t('common.skipToContent') }}</a>

  <header class="site-header">
    <a class="brand" href="#/">
      <img :src="logo" :alt="t('common.brandIconAlt')" width="28" height="28" />
      BetterHRBUST
    </a>
    <nav :aria-label="t('nav.docsLabel')">
      <a href="#/">{{ t('nav.backHome') }}</a>
      <a href="#downloads" class="hide-mobile">{{ t('nav.allDownloads') }}</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">{{ t('common.github') }} ↗</a>
      <LanguageSwitch :variant="dark ? 'dark' : 'release'" />
      <button
        class="theme-toggle"
        :aria-label="dark ? t('common.switchToLight') : t('common.switchToDark')"
        @click="emit('toggle-theme')"
      >
        {{ dark ? '☾' : '☼' }}
      </button>
    </nav>
  </header>

  <main id="docs-main" class="docs-page section-container">
    <section class="docs-hero">
      <div class="docs-hero-copy">
        <span class="eyebrow">{{ t('iosDocs.eyebrow') }}</span>
        <h1>{{ t('iosDocs.titleLine1') }}<br />{{ t('iosDocs.titleLine2') }}</h1>
        <p class="docs-lead">
          {{ t('iosDocs.leadBefore') }}<strong>{{ t('iosDocs.leadStrong') }}</strong>{{ t('iosDocs.leadAfter') }}
        </p>

        <div class="docs-meta-pills">
          <span>{{ t('iosDocs.targetVersion', { version: displayVersion }) }}</span>
          <span>{{ t('iosDocs.sysReq') }}</span>
          <span>{{ t('iosDocs.signMethod') }}</span>
        </div>
      </div>

      <aside class="docs-download-card">
        <div class="docs-card-head">
          <img
            class="platform-icon"
            :src="asset('App_Store_logo.svg')"
            alt=""
            width="36"
            height="36"
          />
          <div>
            <h2>{{ t('iosDocs.cardTitle') }}</h2>
            <small>
              {{ ipaStatus }}
            </small>
          </div>
        </div>

        <p class="docs-card-note">
          {{ t('iosDocs.cardNoteBefore') }}<code>.ipa</code>{{ t('iosDocs.cardNoteAfter') }}
        </p>

        <div class="docs-card-actions">
          <a
            class="button primary"
            :href="ipaDownloadUrl"
            target="_blank"
            rel="noopener"
          >
            {{ ipaAsset ? t('iosDocs.downloadIpa', { version: displayVersion }) : t('iosDocs.viewReleaseIpa') }} ↗
          </a>
          <a
            class="button quiet"
            :href="releaseHref"
            target="_blank"
            rel="noopener"
          >
            {{ t('iosDocs.viewReleasePage', { version: release ? displayVersion : t('iosDocs.latest') }) }}
          </a>
        </div>

        <div class="docs-card-links">
          <a href="https://sidestore.io/" target="_blank" rel="noopener noreferrer">
            {{ t('iosDocs.sidestoreSite') }}
          </a>
          <a :href="RELEASES" target="_blank" rel="noopener noreferrer">
            {{ t('iosDocs.historyVersions') }}
          </a>
        </div>
      </aside>
    </section>

    <section class="docs-section" aria-labelledby="docs-steps-title">
      <span class="eyebrow">{{ t('iosDocs.stepsEyebrow') }}</span>
      <h2 id="docs-steps-title">{{ t('iosDocs.stepsTitle') }}</h2>
      <ol class="docs-steps">
        <li v-for="step in steps" :key="step.num">
          <span class="docs-step-num">{{ step.num }}</span>
          <div>
            <h3>{{ step.title }}</h3>
            <p>{{ step.desc }}</p>
          </div>
        </li>
      </ol>
    </section>

    <section class="docs-section" aria-labelledby="docs-faq-title">
      <span class="eyebrow">{{ t('iosDocs.faqEyebrow') }}</span>
      <h2 id="docs-faq-title">{{ t('iosDocs.faqTitle') }}</h2>
      <div class="faq-grid">
        <details v-for="item in faqs" :key="item.q" class="faq-item">
          <summary>{{ item.q }}</summary>
          <p>{{ item.a }}</p>
        </details>
      </div>
    </section>

    <section class="docs-bottom-nav">
      <a class="button quiet" href="#/">{{ t('iosDocs.bottomBackHome') }}</a>
      <a class="button secondary" :href="`${GITHUB_REPO}/issues`" target="_blank" rel="noopener">
        {{ t('iosDocs.bottomFeedback') }}
      </a>
    </section>
  </main>

  <footer class="site-footer">
    <div class="footer-main">
      <span>BetterHRBUST</span>
      <a href="#/">{{ t('nav.backHome') }}</a>
      <a href="https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE" target="_blank" rel="noopener">{{ t('common.mitLicense') }} ↗</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">{{ t('common.github') }} ↗</a>
      <LanguageSwitch :variant="dark ? 'dark' : 'release'" drop-up />
    </div>
    <div class="footer-beian">
      <a href="https://beian.miit.gov.cn/" target="_blank" rel="noopener noreferrer">
        {{ t('common.beianIcp') }}
      </a>
      <a
        href="https://beian.mps.gov.cn/#/query/webSearch"
        target="_blank"
        rel="noopener noreferrer"
        class="beian-gongan"
      >
        <img :src="asset('beian-gongan.png')" :alt="t('common.beianGonganAlt')" width="16" height="16" />
        <span>{{ t('common.beianGongan') }}</span>
      </a>
    </div>
  </footer>
</template>
