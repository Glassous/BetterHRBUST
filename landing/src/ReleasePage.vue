<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { gsap } from 'gsap'
import { Flip } from 'gsap/Flip'
import { ScrollTrigger } from 'gsap/ScrollTrigger'
import {
  GITHUB_REPO,
  IOS_DOCS_HASH,
  RELEASES,
  USERSCRIPT
} from './links.js'
import { releaseAsset, releasePageUrl, releaseStatus } from './release-service.js'
import { useI18n } from './composables/useI18n.js'
import LanguageSwitch from './components/LanguageSwitch.vue'

gsap.registerPlugin(ScrollTrigger, Flip)

const { t } = useI18n()

const props = defineProps({
  dark: { type: Boolean, default: false },
  release: { type: Object, default: null },
  releaseSource: { type: String, default: 'fallback' }
})

const emit = defineEmits(['toggle-theme'])

const dark = computed(() => props.dark)
const release = computed(() => props.release)
const releaseSource = computed(() => props.releaseSource)

const logo = `${import.meta.env.BASE_URL}BetterHRBUST.png`
const asset = (name) => `${import.meta.env.BASE_URL}${name}`

const pageRoot = ref(null)
const lightboxRef = ref(null)
const lightboxImgRef = ref(null)
const lightboxData = ref({ title: '', src: '', alt: '' })
const letters = Array.from('BetterHRBUST')
const ghostLines = computed(() => t('release.ghostLines'))

let motion
let heroObserver
let revealObserver
let scrollFrame
let activeSourceImg = null
let lightboxFlipTween = null
let isClosingLightbox = false

const activeSection = ref('overview')
const showToc = ref(false)
const tocOpen = ref(false)
const taglineRevealed = ref(false)

const versionStatus = computed(() => releaseStatus(release.value, releaseSource.value, t))

const iosGallery = computed(() => {
  const mode = dark.value ? 'dark' : 'light'
  return {
    duoOpen: `screenshots/ios-duo-open-dashboard-${mode}.png`,
    duoClosed: `screenshots/ios-duo-closed-timetable-${mode}.png`,
    iphone: `screenshots/ios-academic-${mode}.png`,
    ipad: `screenshots/ios-ipad-landscape-dashboard-${mode}.png`
  }
})

const tocItems = computed(() => [
  { id: 'overview', label: t('toc.overview') },
  { id: 'feat-timetable', label: t('toc.timetable') },
  { id: 'feat-gpa', label: t('toc.gpa') },
  { id: 'feat-plan', label: t('toc.plan') },
  { id: 'feat-resources', label: t('toc.resources') },
  { id: 'feat-ai', label: t('toc.ai') },
  { id: 'feat-tui', label: t('toc.tui') },
  { id: 'feat-ios', label: t('toc.ios') },
  { id: 'downloads', label: t('toc.downloads') },
  { id: 'faq', label: t('toc.faq') },
  { id: 'guide', label: t('toc.guide') }
])

const featureMedia = {
  'feat-timetable': {
    desktopShot: (isDark) => `screenshots/desktop-timetable-${isDark ? 'dark' : 'light'}.png`,
    androidShot: (isDark) => `screenshots/android-timetable-${isDark ? 'dark' : 'light'}.png`,
    tuiShot: (isDark) => `screenshots/tui-timetable-${isDark ? 'dark' : 'light'}.png`,
    reverse: true
  },
  'feat-gpa': {
    desktopShot: (isDark) => `screenshots/desktop-scores-${isDark ? 'dark' : 'light'}.png`,
    androidShot: (isDark) => `screenshots/android-scores-${isDark ? 'dark' : 'light'}.png`,
    tuiShot: (isDark) => `screenshots/tui-scores-${isDark ? 'dark' : 'light'}.png`,
    reverse: false
  },
  'feat-plan': {
    desktopShot: (isDark) => `screenshots/desktop-plan-${isDark ? 'dark' : 'light'}.png`,
    androidShot: (isDark) => `screenshots/android-exams-${isDark ? 'dark' : 'light'}.png`,
    tuiShot: (isDark) => `screenshots/tui-plan-${isDark ? 'dark' : 'light'}.png`,
    reverse: true
  },
  'feat-resources': {
    desktopShot: (isDark) => `screenshots/desktop-resources-${isDark ? 'dark' : 'light'}.png`,
    androidShot: (isDark) => `screenshots/android-notices-${isDark ? 'dark' : 'light'}.png`,
    tuiShot: (isDark) => `screenshots/tui-notices-${isDark ? 'dark' : 'light'}.png`,
    reverse: false
  },
  'feat-ai': {
    desktopShot: (isDark) => `screenshots/desktop-ai-${isDark ? 'dark' : 'light'}.png`,
    androidShot: (isDark) => `screenshots/android-ai-${isDark ? 'dark' : 'light'}.png`,
    tuiShot: (isDark) => `screenshots/tui-chat-${isDark ? 'dark' : 'light'}.png`,
    reverse: true
  },
  'feat-tui': {
    cliMock: true,
    androidShot: (isDark) => `screenshots/android-scores-${isDark ? 'dark' : 'light'}.png`,
    tuiShot: (isDark) => `screenshots/tui-exams-${isDark ? 'dark' : 'light'}.png`,
    reverse: false
  }
}

const features = computed(() =>
  t('release.features').map((item) => ({
    ...item,
    ...(featureMedia[item.id] || {})
  }))
)

const taglineTokens = computed(() => t('release.taglineTokens'))

const platforms = computed(() => [
  {
    name: t('release.platforms.windows.name'),
    key: 'windows',
    logo: 'Windows_logo.svg',
    description: t('release.platforms.windows.description'),
    requirement: t('release.platforms.windows.requirement'),
    primaryLabel: t('release.platforms.windows.primaryLabel'),
    pattern: /windows-setup\.exe$/i,
    subLinks: [
      { label: t('release.platforms.windows.subPortable'), pattern: /windows-portable\.zip$/i },
      { label: t('release.platforms.windows.subArm64Setup'), pattern: /windows-arm64-setup\.exe$/i },
      { label: t('release.platforms.windows.subArm64Portable'), pattern: /windows-arm64-portable\.zip$/i },
      { label: t('release.platforms.windows.subAll'), pattern: /desktop-all\.zip$/i }
    ]
  },
  {
    name: t('release.platforms.linux.name'),
    key: 'linux',
    logo: 'Linux_logo.svg',
    description: t('release.platforms.linux.description'),
    requirement: t('release.platforms.linux.requirement'),
    primaryLabel: t('release.platforms.linux.primaryLabel'),
    pattern: /desktop-all\.zip$/i,
    subLinks: [
      { label: t('release.platforms.linux.subDeb'), pattern: /linux-amd64\.deb$/i },
      { label: t('release.platforms.linux.subRpm'), pattern: /linux-x86_64\.rpm$/i },
      { label: t('release.platforms.linux.subArm64Deb'), pattern: /linux-arm64\.deb$/i },
      { label: t('release.platforms.linux.subArm64Rpm'), pattern: /linux-aarch64\.rpm$/i }
    ]
  },
  {
    name: t('release.platforms.macos.name'),
    key: 'macos',
    logo: 'Apple_logo.svg',
    description: t('release.platforms.macos.description'),
    requirement: t('release.platforms.macos.requirement'),
    primaryLabel: t('release.platforms.macos.primaryLabel'),
    pattern: /macos-arm64\.pkg$/i,
    subLinks: [
      { label: t('release.platforms.macos.subDmg'), pattern: /macos-arm64\.dmg$/i },
      { label: t('release.platforms.macos.subAppZip'), pattern: /macos-arm64\.app\.zip$/i },
      { label: t('release.platforms.macos.subAll'), pattern: /desktop-all\.zip$/i }
    ]
  },
  {
    name: t('release.platforms.android.name'),
    key: 'android',
    logo: 'Android_logo.svg',
    description: t('release.platforms.android.description'),
    requirement: t('release.platforms.android.requirement'),
    primaryLabel: t('release.platforms.android.primaryLabel'),
    pattern: /-android\.apk$/i,
    subLinks: []
  },
  {
    name: t('release.platforms.ios.name'),
    key: 'ios',
    logo: 'App_Store_logo.svg',
    description: t('release.platforms.ios.description'),
    requirement: t('release.platforms.ios.requirement'),
    primaryLabel: t('release.platforms.ios.primaryLabel'),
    isInternalDoc: true,
    href: IOS_DOCS_HASH,
    subLinks: []
  },
  {
    name: t('release.platforms.userscript.name'),
    key: 'userscript',
    logo: 'Tampermonkey_logo.svg',
    description: t('release.platforms.userscript.description'),
    requirement: t('release.platforms.userscript.requirement'),
    primaryLabel: t('release.platforms.userscript.primaryLabel'),
    fallbackHref: USERSCRIPT,
    subLinks: []
  }
])

const faqs = computed(() => t('release.faqs'))

function resolveAssetUrl(pattern) {
  return releaseAsset(release.value, pattern)?.browser_download_url || releasePageUrl(release.value)
}

function downloadPrimary(platform) {
  if (platform.key === 'userscript') return USERSCRIPT
  if (platform.isInternalDoc) return platform.href
  if (platform.isRepoDoc) return platform.fallbackHref
  return resolveAssetUrl(platform.pattern)
}

function downloadLabel(platform) {
  if (platform.key === 'userscript' || platform.isRepoDoc || releaseAsset(release.value, platform.pattern)) {
    return platform.primaryLabel
  }
  return t('release.viewReleasePrefix', { label: platform.primaryLabel })
}

function downloadSub(link) {
  return resolveAssetUrl(link.pattern)
}

function subLabel(link) {
  return releaseAsset(release.value, link.pattern)
    ? link.label
    : t('release.viewReleaseSuffix', { label: link.label })
}

function toggleTheme() {
  emit('toggle-theme')
}

function resetLightboxState() {
  lightboxFlipTween?.kill()
  lightboxFlipTween = null
  isClosingLightbox = false
  if (activeSourceImg) {
    activeSourceImg.style.visibility = ''
    delete activeSourceImg.dataset.flipId
    activeSourceImg = null
  }
  const dialog = lightboxRef.value
  if (dialog) {
    dialog.classList.remove('is-flipping', 'is-closing')
  }
  if (lightboxImgRef.value) {
    gsap.set(lightboxImgRef.value, { clearProps: 'all' })
  }
}

function getRenderedImageRect(img) {
  const box = img.getBoundingClientRect()
  const nw = img.naturalWidth
  const nh = img.naturalHeight
  if (!nw || !nh || !box.width || !box.height) return box
  const fit = window.getComputedStyle(img).objectFit
  if (fit !== 'contain') return box
  const scale = Math.min(box.width / nw, box.height / nh)
  const w = nw * scale
  const h = nh * scale
  return {
    left: box.left + (box.width - w) / 2,
    top: box.top + (box.height - h) / 2,
    width: w,
    height: h
  }
}

async function openLightbox(title, src, alt, event) {
  const dialog = lightboxRef.value
  if (!dialog) return

  resetLightboxState()

  const triggerEl = event?.currentTarget
  const sourceImg = triggerEl?.querySelector('img') ?? null
  const reduceMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches

  let fromRect = null
  if (sourceImg && !reduceMotion) {
    activeSourceImg = sourceImg
    fromRect = getRenderedImageRect(sourceImg)
  }

  lightboxData.value = { title, src: asset(src), alt }
  await nextTick()

  if (!dialog.open) {
    dialog.showModal()
  }

  const targetImg = lightboxImgRef.value
  if (!fromRect || !targetImg) return

  if (!targetImg.complete) {
    await targetImg.decode().catch(() => {})
  }
  if (!dialog.open || !activeSourceImg) return

  const toRect = getRenderedImageRect(targetImg)
  if (!toRect.width || !toRect.height) return

  // 使用单一等比缩放系数，避免 source/target DOM 盒比例不一致导致末尾拉伸跳变
  const dx = fromRect.left + fromRect.width / 2 - (toRect.left + toRect.width / 2)
  const dy = fromRect.top + fromRect.height / 2 - (toRect.top + toRect.height / 2)
  const uniformScale = fromRect.width / toRect.width

  activeSourceImg.style.visibility = 'hidden'
  dialog.classList.add('is-flipping')

  const head = dialog.querySelector('.lightbox-head')
  if (head) {
    gsap.fromTo(head, { opacity: 0, y: -8 }, { opacity: 1, y: 0, duration: 0.28, ease: 'power2.out', clearProps: 'transform,opacity' })
  }

  lightboxFlipTween = gsap.fromTo(
    targetImg,
    { x: dx, y: dy, scale: uniformScale, transformOrigin: 'center center' },
    {
      x: 0,
      y: 0,
      scale: 1,
      duration: 0.42,
      ease: 'power3.out',
      force3D: true,
      clearProps: 'transform,transformOrigin',
      onComplete: () => {
        dialog.classList.remove('is-flipping')
        lightboxFlipTween = null
      }
    }
  )
}

function finishCloseLightbox() {
  const dialog = lightboxRef.value
  resetLightboxState()
  if (dialog?.open) {
    dialog.close()
  }
  lightboxData.value = { title: '', src: '', alt: '' }
}

function closeLightbox() {
  const dialog = lightboxRef.value
  if (!dialog?.open || isClosingLightbox) return

  const reduceMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches
  const targetImg = lightboxImgRef.value

  if (reduceMotion || !activeSourceImg || !targetImg || !activeSourceImg.isConnected) {
    finishCloseLightbox()
    return
  }

  const fromRect = getRenderedImageRect(targetImg)
  const toRect = getRenderedImageRect(activeSourceImg)
  if (!fromRect.width || !toRect.width) {
    finishCloseLightbox()
    return
  }

  const dx = toRect.left + toRect.width / 2 - (fromRect.left + fromRect.width / 2)
  const dy = toRect.top + toRect.height / 2 - (fromRect.top + fromRect.height / 2)
  const uniformScale = toRect.width / fromRect.width

  isClosingLightbox = true
  lightboxFlipTween?.kill()
  dialog.classList.add('is-flipping', 'is-closing')

  lightboxFlipTween = gsap.to(targetImg, {
    x: dx,
    y: dy,
    scale: uniformScale,
    transformOrigin: 'center center',
    duration: 0.32,
    ease: 'power3.inOut',
    force3D: true,
    onComplete: finishCloseLightbox
  })
}

function openTocOverlay() {
  tocOpen.value = true
}

function closeTocOverlay() {
  tocOpen.value = false
}

function onTocKeydown(event) {
  if (event.key === 'Escape' && tocOpen.value) {
    closeTocOverlay()
  }
}

function onDialogClick(event) {
  const dialog = lightboxRef.value
  if (!dialog || event.target !== dialog) return
  const rect = dialog.getBoundingClientRect()
  const inside =
    rect.top <= event.clientY &&
    event.clientY <= rect.top + rect.height &&
    rect.left <= event.clientX &&
    event.clientX <= rect.left + rect.width
  if (!inside) closeLightbox()
}

function syncActiveSection() {
  scrollFrame = undefined
  const headerHeight = document.querySelector('.site-header')?.getBoundingClientRect().height ?? 70
  const marker = headerHeight + Math.min(window.innerHeight * 0.18, 160)
  let current = tocItems.value[0].id

  for (const { id } of tocItems.value) {
    const section = document.getElementById(id)
    if (section && section.getBoundingClientRect().top <= marker) current = id
  }

  activeSection.value = current
}

function onScroll() {
  if (scrollFrame !== undefined) return
  scrollFrame = requestAnimationFrame(syncActiveSection)
}

function scrollToTop() {
  const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches
  window.scrollTo({ top: 0, behavior: reduce ? 'auto' : 'smooth' })
}

onMounted(() => {
  window.addEventListener('keydown', onTocKeydown)
  window.addEventListener('scroll', onScroll, { passive: true })
  window.addEventListener('resize', onScroll)
  syncActiveSection()

  if (typeof IntersectionObserver !== 'undefined') {
    const heroEl = pageRoot.value?.querySelector('.hero')
    if (heroEl) {
      heroObserver = new IntersectionObserver(
        (entries) => {
          showToc.value = !entries[0].isIntersecting
        },
        { threshold: 0.15 }
      )
      heroObserver.observe(heroEl)
    } else {
      showToc.value = true
    }

    const taglineEl = document.getElementById('tagline-reveal')
    if (taglineEl) {
      if (window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches) {
        taglineRevealed.value = true
      } else {
        revealObserver = new IntersectionObserver(
          (entries) => {
            if (entries.some((e) => e.isIntersecting)) {
              taglineRevealed.value = true
              revealObserver?.disconnect()
            }
          },
          { threshold: 0.35 }
        )
        revealObserver.observe(taglineEl)
      }
    }
  } else {
    taglineRevealed.value = true
  }

  motion = gsap.matchMedia()
  motion.add(
    { animate: '(prefers-reduced-motion: no-preference)', finePointer: '(hover: hover) and (pointer: fine)' },
    (context) => {
      if (!context.conditions.animate) return
      const root = pageRoot.value
      const hero = root.querySelector('.hero')
      gsap
        .timeline({ defaults: { ease: 'power3.out' } })
        .from('.hero-content > .eyebrow', { y: 15, opacity: 0, duration: 0.65 })
        .from('.hero-letter', { y: 55, opacity: 0, rotationX: 30, duration: 0.9, stagger: 0.035 }, '-=.4')
        .from('.hero-tagline, .hero-description', { y: 24, opacity: 0, duration: 0.8, stagger: 0.12 }, '-=.65')
        .from('.hero-actions, .hero-meta', { y: 18, opacity: 0, duration: 0.65, stagger: 0.1 }, '-=.55')
      gsap.to('.shape', {
        y: (i) => (i % 2 ? -1 : 1) * (14 + i * 2),
        rotation: (i) => (i % 3 ? 6 : -5),
        duration: (i) => 7 + i * 0.8,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
        stagger: 0.2
      })
      const words = root.querySelectorAll('.ghost-line')
      gsap.set(words, { opacity: 0 })
      const cycle = gsap.timeline({ repeat: -1 })
      words.forEach((word) => {
        cycle
          .fromTo(word, { opacity: 0, y: 35 }, { opacity: 1, y: 0, duration: 1.8, ease: 'sine.out' })
          .to(word, { opacity: 0, y: -25, duration: 1.5, ease: 'sine.in' }, '+=4')
      })
      gsap.to('.scroll-cue .mouse', { y: 5, duration: 1.2, repeat: -1, yoyo: true, ease: 'sine.inOut' })
      gsap.to('.hero-content', {
        y: -45,
        opacity: 0.15,
        ease: 'none',
        scrollTrigger: { trigger: hero, start: 'top top', end: 'bottom top', scrub: 1 }
      })
      gsap.to('.hero-ghost', {
        y: -70,
        x: -65,
        ease: 'none',
        scrollTrigger: { trigger: hero, start: 'top top', end: 'bottom top', scrub: 0.8 }
      })
      gsap.from('.section-heading > *', {
        y: 30,
        opacity: 0,
        stagger: 0.12,
        duration: 0.8,
        scrollTrigger: { trigger: '.section-heading', start: 'top 85%', once: true }
      })
      gsap.from('.workspace-preview', {
        y: 55,
        opacity: 0,
        duration: 1,
        scrollTrigger: { trigger: '.workspace-preview', start: 'top 85%', once: true }
      })
      root.querySelectorAll('.feature-row').forEach((row) => {
        const copy = row.querySelector('.feature-copy')
        const preview = row.querySelector('.tri-preview')
        const reveal = gsap.timeline({ scrollTrigger: { trigger: row, start: 'top 85%', once: true } })
        reveal.from(copy.children, { y: 28, opacity: 0, duration: 0.75, stagger: 0.08, ease: 'power3.out' })
        if (preview) {
          reveal.from(preview, { y: 48, opacity: 0, duration: 0.85, ease: 'power3.out' }, 0.12)
        }
      })
      gsap.from('.download-card', {
        y: 32,
        opacity: 0,
        duration: 0.7,
        scrollTrigger: { trigger: '.download-grid', start: 'top 85%', once: true }
      })
      gsap.from('.guide-section li', {
        y: 24,
        opacity: 0,
        stagger: 0.1,
        duration: 0.7,
        scrollTrigger: { trigger: '.guide-section ol', start: 'top 85%', once: true }
      })
      if (context.conditions.finePointer) {
        const x = gsap.quickTo(root.querySelector('.geometry'), 'x', { duration: 1.4, ease: 'power3.out' })
        const y = gsap.quickTo(root.querySelector('.geometry'), 'y', { duration: 1.4, ease: 'power3.out' })
        const move = (event) => {
          const box = hero.getBoundingClientRect()
          x((event.clientX - box.left - box.width / 2) * 0.012)
          y((event.clientY - box.top - box.height / 2) * 0.012)
        }
        const leave = () => {
          x(0)
          y(0)
        }
        hero.addEventListener('pointermove', move, { passive: true })
        hero.addEventListener('pointerleave', leave)
        return () => {
          hero.removeEventListener('pointermove', move)
          hero.removeEventListener('pointerleave', leave)
        }
      }
    },
    pageRoot.value
  )
})

onUnmounted(() => {
  window.removeEventListener('keydown', onTocKeydown)
  window.removeEventListener('scroll', onScroll)
  window.removeEventListener('resize', onScroll)
  if (scrollFrame !== undefined) cancelAnimationFrame(scrollFrame)
  resetLightboxState()
  motion?.revert()
  heroObserver?.disconnect()
  revealObserver?.disconnect()
})
</script>

<template>
  <a class="skip-link" href="#main">{{ t('common.skipToContent') }}</a>

  <header class="site-header">
    <a class="brand" href="#">
      <img :src="logo" :alt="t('common.brandIconAlt')" width="28" height="28" />
      BetterHRBUST
    </a>
    <nav :aria-label="t('nav.mainLabel')">
      <a href="#overview" class="hide-mobile">{{ t('nav.features') }}</a>
      <a href="#downloads">{{ t('nav.downloads') }}</a>
      <a href="#faq" class="hide-mobile">{{ t('nav.faq') }}</a>
      <a href="#guide" class="hide-mobile">{{ t('nav.guide') }}</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">{{ t('common.github') }} ↗</a>
      <LanguageSwitch :variant="dark ? 'dark' : 'release'" />
      <button
        class="theme-toggle"
        :aria-label="dark ? t('common.switchToLight') : t('common.switchToDark')"
        @click="toggleTheme"
      >
        {{ dark ? '☾' : '☼' }}
      </button>
    </nav>
  </header>

  <!-- 宽屏右侧悬浮目录 -->
  <aside class="page-toc" :class="{ 'is-visible': showToc }" :aria-label="t('toc.label')">
    <div class="toc-heading">{{ t('toc.heading') }}</div>
    <ul class="toc-list">
      <li v-for="item in tocItems" :key="item.id">
        <a
          :href="`#${item.id}`"
          class="toc-link"
          :class="{ active: activeSection === item.id }"
          :aria-current="activeSection === item.id ? 'location' : undefined"
        >
          <span class="toc-dot" aria-hidden="true"></span>
          <span>{{ item.label }}</span>
        </a>
      </li>
    </ul>
  </aside>

  <!-- 窄屏/中屏悬浮目录触发按钮（首屏隐藏） -->
  <button
    type="button"
    class="toc-fab"
    :class="{ 'is-visible': showToc && !tocOpen }"
    :aria-label="t('toc.open')"
    :aria-expanded="tocOpen ? 'true' : 'false'"
    @click="openTocOverlay"
  >
    <span class="toc-fab-icon" aria-hidden="true">
      <i></i><i></i><i></i>
    </span>
    <span>{{ t('toc.button') }}</span>
  </button>

  <!-- 响应式全屏覆盖式目录浮层 -->
  <div
    class="toc-overlay"
    :class="{ 'is-open': tocOpen }"
    :aria-hidden="tocOpen ? 'false' : 'true'"
    role="dialog"
    aria-modal="true"
    :aria-label="t('toc.dialogLabel')"
    @click.self="closeTocOverlay"
  >
    <div class="toc-overlay-panel">
      <div class="toc-overlay-head">
        <span class="toc-overlay-title">{{ t('toc.heading') }}</span>
        <button
          type="button"
          class="toc-overlay-close"
          :aria-label="t('toc.close')"
          @click="closeTocOverlay"
        >
          {{ t('common.close') }}
        </button>
      </div>
      <ul class="toc-overlay-list">
        <li
          v-for="(item, idx) in tocItems"
          :key="item.id"
          class="toc-overlay-item"
          :style="{ transitionDelay: tocOpen ? `${Math.min(idx * 35, 320)}ms` : '0ms' }"
        >
          <a
            :href="`#${item.id}`"
            class="toc-overlay-link"
            :class="{ active: activeSection === item.id }"
            :aria-current="activeSection === item.id ? 'location' : undefined"
            @click="closeTocOverlay"
          >
            <span class="toc-dot" aria-hidden="true"></span>
            <span>{{ item.label }}</span>
          </a>
        </li>
      </ul>
    </div>
  </div>

  <main id="main" ref="pageRoot">
    <section class="hero" aria-labelledby="hero-title">
      <div class="geometry" aria-hidden="true">
        <i v-for="n in 12" :key="n" :class="`shape shape-${n}`"></i>
      </div>
      <div class="hero-ghost" aria-hidden="true">
        <span v-for="line in ghostLines" :key="line" class="ghost-line">{{ line }}</span>
      </div>
      <div class="hero-content">
        <span class="eyebrow">{{ t('release.eyebrow') }}</span>
        <h1 id="hero-title" aria-label="BetterHRBUST">
          <span v-for="(letter, index) in letters" :key="index" class="hero-letter" aria-hidden="true">{{ letter }}</span>
        </h1>
        <p class="hero-tagline">{{ t('release.tagline') }}</p>
        <p class="hero-description">
          {{ t('release.descriptionLine1') }}<br />
          {{ t('release.descriptionLine2') }}
        </p>
        <div class="hero-actions">
          <a class="button primary" href="#downloads">{{ t('release.downloadNow') }}</a>
          <a class="button quiet" href="#guide">{{ t('release.usageGuide') }}</a>
          <a class="button quiet" :href="GITHUB_REPO" target="_blank" rel="noopener">{{ t('release.githubRepo') }}</a>
        </div>
        <div class="hero-meta">
          <span>{{ t('release.openSourceMit') }}</span>
          <span>{{ t('release.platformsMeta') }}</span>
          <a
            class="hero-badge"
            href="https://awesomemygo.dev/apps/betterhrbust"
            target="_blank"
            rel="noopener noreferrer"
          >
            <img
              src="https://awesomemygo.dev/badge.svg"
              alt="Featured on Awesome My Go"
              width="200"
              height="28"
            />
          </a>
        </div>
      </div>
      <a class="scroll-cue" href="#overview">
        <span class="mouse"></span>
        {{ t('release.scrollCue') }}
      </a>
    </section>

    <section id="features" class="features section-container">
      <!-- 概览：三端同屏 -->
      <div id="overview" class="overview-row">
        <div class="section-heading">
          <span class="eyebrow">{{ t('release.overviewEyebrow') }}</span>
          <h2>{{ t('release.overviewTitleLine1') }}<br />{{ t('release.overviewTitleLine2') }}</h2>
          <p>
            {{ t('release.overviewDesc') }}
          </p>
          <div class="tags">
            <span v-for="tag in t('release.overviewTags')" :key="tag">{{ tag }}</span>
          </div>
        </div>
        <div class="workspace-preview tri-preview">
          <div class="platform-frame app-preview">
            <div class="frame-label">
              <span>{{ t('release.desktopFrame') }}</span>
              <span class="frame-badge">Native MD3E</span>
            </div>
            <button
              type="button"
              class="shot-trigger"
              :aria-label="t('release.desktopOverviewZoom')"
              @click="openLightbox(t('release.desktopOverviewTitle'), `screenshots/desktop-dashboard-${dark ? 'dark' : 'light'}.png`, t('release.desktopOverviewAltZoom'), $event)"
            >
              <div class="shot-media desktop-media">
                <img
                  :src="asset(`screenshots/desktop-dashboard-${dark ? 'dark' : 'light'}.png`)"
                  :alt="t('release.desktopOverviewAlt')"
                  loading="lazy"
                />
              </div>
            </button>
          </div>
          <div class="tri-subgrid">
            <div class="shot-card">
              <div class="frame-label">
                <span>{{ t('release.androidFrame') }}</span>
                <span class="frame-badge">Compose</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                :aria-label="t('release.androidOverviewZoom')"
                @click="openLightbox(t('release.androidOverviewTitle'), `screenshots/android-dashboard-${dark ? 'dark' : 'light'}.png`, t('release.androidOverviewAltZoom'), $event)"
              >
                <div class="shot-media phone-media">
                  <img
                    :src="asset(`screenshots/android-dashboard-${dark ? 'dark' : 'light'}.png`)"
                    :alt="t('release.androidOverviewAlt')"
                    loading="lazy"
                  />
                </div>
              </button>
            </div>
            <div class="shot-card">
              <div class="frame-label">
                <span>{{ t('release.tuiFrame') }}</span>
                <span class="frame-badge">Bubble Tea</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                :aria-label="t('release.tuiOverviewZoom')"
                @click="openLightbox(t('release.tuiOverviewTitle'), `screenshots/tui-dashboard-${dark ? 'dark' : 'light'}.png`, t('release.tuiOverviewAltZoom'), $event)"
              >
                <div class="shot-media tui-media">
                  <img
                    :src="asset(`screenshots/tui-dashboard-${dark ? 'dark' : 'light'}.png`)"
                    :alt="t('release.tuiOverviewAlt')"
                    loading="lazy"
                  />
                </div>
              </button>
            </div>
          </div>
        </div>
      </div>

      <!-- 01 - 06 功能行：每个功能展示 桌面端 / Android / TUI 三张视图 -->
      <article
        v-for="feat in features"
        :id="feat.id"
        :key="feat.id"
        class="feature-row"
        :class="{ reverse: feat.reverse }"
      >
        <div class="feature-copy">
          <span class="feature-number">{{ feat.number }}</span>
          <h3>{{ feat.title }}</h3>
          <p>{{ feat.desc }}</p>
          <div class="tags">
            <span v-for="tag in feat.tags" :key="tag">{{ tag }}</span>
          </div>
        </div>

        <div class="tri-preview">
          <div class="platform-frame app-preview">
            <div class="frame-label">
              <span>{{ feat.desktopLabel }}</span>
              <span v-if="!feat.cliMock" class="frame-badge">Desktop</span>
            </div>
            <div v-if="feat.cliMock" class="cli-mock" :aria-label="t('release.cliMockLabel')">
              <div class="cli-titlebar" aria-hidden="true">
                <i class="cli-dot cli-dot-r"></i>
                <i class="cli-dot cli-dot-y"></i>
                <i class="cli-dot cli-dot-g"></i>
                <span class="cli-title">Windows PowerShell — BetterHRBUSTCLI</span>
              </div>
              <div class="cli-screen">
                <div class="cli-mock-line"><span class="cli-prompt">PS D:\&gt;</span> BetterHRBUSTCLI summary</div>
                <div class="cli-mock-out">学号 2401234567 · 林同学 · 第 6 周 (2026 秋)</div>
                <div class="cli-mock-out">必修 GPA: 4.12   加权均分: 91.20   学位绩点: 4.16 (达标)</div>
                <div class="cli-mock-line cli-gap"><span class="cli-prompt">PS D:\&gt;</span> BetterHRBUSTCLI exams --json</div>
                <pre class="cli-json">{
  <span class="cli-key">"ok"</span>: <span class="cli-bool">true</span>,
  <span class="cli-key">"command"</span>: <span class="cli-str">"exams"</span>,
  <span class="cli-key">"upcoming"</span>: [
    { <span class="cli-key">"course"</span>: <span class="cli-str">"计算机网络"</span>, <span class="cli-key">"daysLeft"</span>: <span class="cli-num">10</span>, <span class="cli-key">"location"</span>: <span class="cli-str">"示例楼B-203 · 18号"</span> },
    { <span class="cli-key">"course"</span>: <span class="cli-str">"操作系统"</span>, <span class="cli-key">"daysLeft"</span>: <span class="cli-num">16</span>, <span class="cli-key">"location"</span>: <span class="cli-str">"示例楼A-205 · 07号"</span> }
  ]
}</pre>
                <div class="cli-mock-line cli-gap"><span class="cli-prompt">PS D:\&gt;</span> <span class="cli-cursor" aria-hidden="true"></span></div>
              </div>
            </div>
            <button
              v-else
              type="button"
              class="shot-trigger"
              :aria-label="t('release.zoomPrefix', { label: feat.desktopLabel })"
              @click="openLightbox(feat.desktopLabel, feat.desktopShot(dark), t('release.shotAltZoom', { label: feat.desktopLabel }), $event)"
            >
              <div class="shot-media desktop-media">
                <img
                  :src="asset(feat.desktopShot(dark))"
                  :alt="t('release.shotAlt', { label: feat.desktopLabel })"
                  loading="lazy"
                />
              </div>
            </button>
          </div>
          <div class="tri-subgrid">
            <div class="shot-card">
              <div class="frame-label">
                <span>{{ feat.androidLabel }}</span>
                <span class="frame-badge">Android</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                :aria-label="t('release.zoomPrefix', { label: feat.androidLabel })"
                @click="openLightbox(feat.androidLabel, feat.androidShot(dark), t('release.shotAltZoom', { label: feat.androidLabel }), $event)"
              >
                <div class="shot-media phone-media">
                  <img
                    :src="asset(feat.androidShot(dark))"
                    :alt="t('release.shotAlt', { label: feat.androidLabel })"
                    loading="lazy"
                  />
                </div>
              </button>
            </div>
            <div class="shot-card">
              <div class="frame-label">
                <span>{{ feat.tuiLabel }}</span>
                <span class="frame-badge">TUI</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                :aria-label="t('release.zoomPrefix', { label: feat.tuiLabel })"
                @click="openLightbox(feat.tuiLabel, feat.tuiShot(dark), t('release.shotAltZoom', { label: feat.tuiLabel }), $event)"
              >
                <div class="shot-media tui-media">
                  <img
                    :src="asset(feat.tuiShot(dark))"
                    :alt="t('release.shotAlt', { label: feat.tuiLabel })"
                    loading="lazy"
                  />
                </div>
              </button>
            </div>
          </div>
        </div>
      </article>

      <!-- 07 iOS 原生多形态介绍区（iPhone / iPhone Duo / iPad） -->
      <article id="feat-ios" class="feature-row ios-feature-row ios-showcase-full">
        <div class="feature-copy ios-showcase-head">
          <span class="feature-number">{{ t('release.iosNumber') }}</span>
          <h3>{{ t('release.iosTitle') }}</h3>
          <p>
            {{ t('release.iosDesc') }}
          </p>
          <div class="tags">
            <span v-for="tag in t('release.iosTags')" :key="tag">{{ tag }}</span>
          </div>
          <a class="text-link ios-doc-link" :href="IOS_DOCS_HASH">{{ t('release.iosDocLink') }}</a>
        </div>

        <div class="ios-gallery-stack">
          <!-- 第一行：iPhone Duo 展开态 & 折叠态并排 -->
          <div class="platform-frame app-preview">
            <div class="frame-label">
              <span>{{ t('release.iosDuoFrame') }}</span>
              <span class="frame-badge">Foldable</span>
            </div>
            <div class="ios-duo-pair">
              <button
                type="button"
                class="shot-trigger ios-duo-open-slot"
                :aria-label="t('release.iosDuoOpenZoom')"
                @click="openLightbox(t('release.iosDuoOpenTitle'), iosGallery.duoOpen, t('release.iosDuoOpenAlt'), $event)"
              >
                <div class="shot-media ios-duo-media">
                  <img :src="asset(iosGallery.duoOpen)" :alt="t('release.iosDuoOpenAlt')" loading="lazy" />
                </div>
                <span class="ios-pair-caption">{{ t('release.iosDuoOpenCaption') }}</span>
              </button>
              <button
                type="button"
                class="shot-trigger ios-duo-closed-slot"
                :aria-label="t('release.iosDuoClosedZoom')"
                @click="openLightbox(t('release.iosDuoClosedTitle'), iosGallery.duoClosed, t('release.iosDuoClosedAlt'), $event)"
              >
                <div class="shot-media ios-duo-closed-media">
                  <img :src="asset(iosGallery.duoClosed)" :alt="t('release.iosDuoClosedAlt')" loading="lazy" />
                </div>
                <span class="ios-pair-caption">{{ t('release.iosDuoClosedCaption') }}</span>
              </button>
            </div>
          </div>

          <!-- 第二行：iPhone + iPad 横屏 -->
          <div class="ios-row-2">
            <div class="shot-card">
              <div class="frame-label">
                <span>{{ t('release.iosPhoneFrame') }}</span>
                <span class="frame-badge">iPhone</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                :aria-label="t('release.iosPhoneZoom')"
                @click="openLightbox(t('release.iosPhoneFrame'), iosGallery.iphone, t('release.iosPhoneAlt'), $event)"
              >
                <div class="shot-media ios-portrait-media">
                  <img :src="asset(iosGallery.iphone)" :alt="t('release.iosPhoneAlt')" loading="lazy" />
                </div>
              </button>
            </div>
            <div class="shot-card">
              <div class="frame-label">
                <span>{{ t('release.iosIpadFrame') }}</span>
                <span class="frame-badge">iPad Landscape</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                :aria-label="t('release.iosIpadZoom')"
                @click="openLightbox(t('release.iosIpadFrame'), iosGallery.ipad, t('release.iosIpadAlt'), $event)"
              >
                <div class="shot-media ios-ipad-media">
                  <img :src="asset(iosGallery.ipad)" :alt="t('release.iosIpadAlt')" loading="lazy" />
                </div>
              </button>
            </div>
          </div>
        </div>
      </article>
    </section>

    <!-- B11 强制核心主张逐词揭示区 -->
    <section id="tagline-reveal" class="tagline-reveal" :aria-label="t('release.taglineAria')">
      <div class="tagline-reveal-inner">
        <span class="eyebrow">{{ t('release.taglineEyebrow') }}</span>
        <p class="tagline-reveal-text">
          <span
            v-for="(token, idx) in taglineTokens"
            :key="idx"
            class="reveal-word"
            :class="{ 'is-visible': taglineRevealed }"
            :style="{ transitionDelay: taglineRevealed ? `${idx * 70}ms` : '0ms' }"
          >
            {{ token }}
          </span>
        </p>
      </div>
    </section>

    <!-- 下载区（覆盖 Windows / Linux / macOS / Android / iOS / 油猴） -->
    <section id="downloads" class="download-section section-container">
      <span class="eyebrow">{{ t('release.downloadsEyebrow') }}</span>
      <h2>{{ t('release.downloadsTitle') }}</h2>
      <p class="section-subtitle">{{ versionStatus }}</p>

      <div class="download-grid">
        <article v-for="platform in platforms" :key="platform.key" class="download-card">
          <img
            class="platform-icon"
            :class="{ 'platform-icon-invert': platform.key === 'macos' || platform.key === 'userscript' }"
            :src="asset(platform.logo)"
            alt=""
            width="36"
            height="36"
          />
          <h3>{{ platform.name }}</h3>
          <p>{{ platform.description }}</p>
          <small>{{ platform.requirement }}</small>

          <div class="download-card-actions">
            <span v-if="platform.soon" class="button soon-badge" aria-disabled="true">
              {{ platform.primaryLabel }}
            </span>
            <a
              v-else-if="platform.isInternalDoc"
              class="button secondary"
              :href="platform.href"
            >
              {{ platform.primaryLabel }} →
            </a>
            <a
              v-else
              class="button secondary"
              :href="downloadPrimary(platform)"
              target="_blank"
              rel="noopener"
            >
              {{ downloadLabel(platform) }} ↗
            </a>
            <div v-if="platform.subLinks.length" class="download-sub-links">
              <a
                v-for="sub in platform.subLinks"
                :key="sub.label"
                class="download-sub-link"
                :href="downloadSub(sub)"
                target="_blank"
                rel="noopener"
              >
                {{ subLabel(sub) }}
              </a>
            </div>
          </div>
        </article>
      </div>

      <p class="download-note">
        {{ t('release.downloadNoteBefore') }}<a :href="`${GITHUB_REPO}/tree/main/tui#readme`" target="_blank" rel="noopener">{{ t('release.downloadNoteTuiLink') }}</a>{{ t('release.downloadNoteMiddle') }}<a :href="RELEASES" target="_blank" rel="noopener">{{ t('release.downloadNoteAllReleases') }}</a>
      </p>
    </section>

    <!-- 常见问题 FAQ -->
    <section id="faq" class="faq-section section-container">
      <span class="eyebrow">{{ t('release.faqEyebrow') }}</span>
      <h2>{{ t('release.faqTitle') }}</h2>
      <div class="faq-grid">
        <details v-for="item in faqs" :key="item.q" class="faq-item">
          <summary>{{ item.q }}</summary>
          <p>{{ item.a }}</p>
        </details>
      </div>
    </section>

    <!-- 三步使用指南 -->
    <section id="guide" class="guide-section section-container">
      <span class="eyebrow">{{ t('release.guideEyebrow') }}</span>
      <h2>{{ t('release.guideTitle') }}</h2>
      <ol>
        <li>
          <span>01</span>
          <div>
            <h3>{{ t('release.guideSteps.s1Title') }}</h3>
            <p>{{ t('release.guideSteps.s1Before') }}<a :href="IOS_DOCS_HASH" class="inline-doc-link">{{ t('release.guideSteps.s1Link') }}</a>{{ t('release.guideSteps.s1After') }}</p>
          </div>
        </li>
        <li>
          <span>02</span>
          <div>
            <h3>{{ t('release.guideSteps.s2Title') }}</h3>
            <p>{{ t('release.guideSteps.s2Desc') }}</p>
          </div>
        </li>
        <li>
          <span>03</span>
          <div>
            <h3>{{ t('release.guideSteps.s3Title') }}</h3>
            <p>{{ t('release.guideSteps.s3Desc') }}</p>
          </div>
        </li>
      </ol>
      <a class="text-link" :href="`${GITHUB_REPO}#readme`" target="_blank" rel="noopener">{{ t('release.guideFullReadme') }}</a>
    </section>

    <section class="closing section-container">
      <h2>{{ t('release.closingTitle') }}</h2>
      <p>
        {{ t('release.closingDesc1') }}<br />
        {{ t('release.closingDesc2') }}
      </p>
      <a class="button primary" :href="`${GITHUB_REPO}/issues`" target="_blank" rel="noopener">{{ t('release.closingCta') }}</a>
    </section>
  </main>

  <footer class="site-footer">
    <div class="footer-main">
      <span>BetterHRBUST</span>
      <a href="https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE" target="_blank" rel="noopener">{{ t('common.mitLicense') }} ↗</a>
      <a href="https://github.com/Glassous/BetterHRBUST/graphs/contributors?all=1" target="_blank" rel="noopener">{{ t('common.contributors') }} ↗</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">{{ t('common.github') }} ↗</a>
      <a href="#">{{ t('common.backToTop') }} ↑</a>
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

  <button type="button" class="back-to-top" :aria-label="t('common.backToTop')" @click="scrollToTop">
    <svg viewBox="0 0 20 20" aria-hidden="true" focusable="false">
      <path
        d="M10 16V4M4.5 9.5 10 4l5.5 5.5"
        fill="none"
        stroke="currentColor"
        stroke-width="1.8"
        stroke-linecap="round"
        stroke-linejoin="round"
      />
    </svg>
  </button>

  <dialog
    ref="lightboxRef"
    class="lightbox"
    closedby="any"
    :aria-label="lightboxData.title || t('release.lightboxFallback')"
    @cancel.prevent="closeLightbox"
    @click="onDialogClick"
  >
    <div class="lightbox-head">
      <span>{{ lightboxData.title }}</span>
      <button type="button" class="lightbox-close" @click="closeLightbox">{{ t('common.close') }}</button>
    </div>
    <div class="lightbox-body">
      <img
        v-if="lightboxData.src"
        ref="lightboxImgRef"
        data-flip-id="lightbox-shot"
        :src="lightboxData.src"
        :alt="lightboxData.alt"
      />
    </div>
  </dialog>
</template>
