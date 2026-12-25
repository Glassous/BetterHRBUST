<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { gsap } from 'gsap'
import { Flip } from 'gsap/Flip'
import { ScrollTrigger } from 'gsap/ScrollTrigger'
import {
  ANDROID_APK,
  DESKTOP_ALL,
  GITHUB_REPO,
  IOS_DOCS_HASH,
  LINUX_ARM64_DEB,
  LINUX_ARM64_RPM,
  LINUX_DEB,
  LINUX_RPM,
  MACOS_APP_ZIP,
  MACOS_DMG,
  MACOS_PKG,
  RELEASES,
  USERSCRIPT,
  WINDOWS_ARM64_PORTABLE,
  WINDOWS_ARM64_SETUP,
  WINDOWS_PORTABLE,
  WINDOWS_SETUP
} from './links.js'

gsap.registerPlugin(ScrollTrigger, Flip)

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
const ghostLines = ['校园日常，清晰有序', '多端同源，本地优先', '把注意力，留给学习']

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

const version = computed(() => release.value?.tag_name || 'v2.2.0（即将发布）')

const iosGallery = computed(() => {
  const mode = dark.value ? 'dark' : 'light'
  return {
    duoOpen: `screenshots/ios-duo-open-dashboard-${mode}.png`,
    duoClosed: `screenshots/ios-duo-closed-timetable-${mode}.png`,
    iphone: `screenshots/ios-academic-${mode}.png`,
    ipad: `screenshots/ios-ipad-landscape-dashboard-${mode}.png`
  }
})

const tocItems = [
  { id: 'overview', label: '概览工作台' },
  { id: 'feat-timetable', label: '01 智能课表' },
  { id: 'feat-gpa', label: '02 成绩与 GPA' },
  { id: 'feat-plan', label: '03 方案与考试' },
  { id: 'feat-resources', label: '04 资料与公告' },
  { id: 'feat-ai', label: '05 AI 教务助手' },
  { id: 'feat-tui', label: '06 TUI 与命令行' },
  { id: 'feat-ios', label: '07 iOS' },
  { id: 'downloads', label: '下载客户端' },
  { id: 'faq', label: '常见问题' },
  { id: 'guide', label: '使用指南' }
]

const features = [
  {
    id: 'feat-timetable',
    number: '01 / 智能课表',
    title: '一周节奏，心中有数。',
    desc: '按周次切换课程安排，区分单双周与实验学时，标注未排课课程。打开课表，就知道今天该去哪栋教学楼。',
    tags: ['单双周过滤', '当日时间轴', '桌面小组件'],
    desktopShot: (isDark) => `screenshots/desktop-timetable-${isDark ? 'dark' : 'light'}.png`,
    desktopLabel: '桌面端 · 课表视图',
    androidShot: (isDark) => `screenshots/android-timetable-${isDark ? 'dark' : 'light'}.png`,
    androidLabel: 'Android · 原生课表',
    tuiShot: (isDark) => `screenshots/tui-timetable-${isDark ? 'dark' : 'light'}.png`,
    tuiLabel: 'TUI · 终端课表',
    reverse: true
  },
  {
    id: 'feat-gpa',
    number: '02 / 成绩与 GPA 分析',
    title: '每一份努力，都有清晰的刻度。',
    desc: '采用哈理工官方五分制绩点口径，必修课独立统计，自动合并重修与补考记录，并提供学位绩点、推免资格自检与挂科学分预警。',
    tags: ['五分制 GPA', '学位绩点算法', '必修课口径'],
    desktopShot: (isDark) => `screenshots/desktop-scores-${isDark ? 'dark' : 'light'}.png`,
    desktopLabel: '桌面端 · 成绩分析',
    androidShot: (isDark) => `screenshots/android-scores-${isDark ? 'dark' : 'light'}.png`,
    androidLabel: 'Android · 成绩与明细',
    tuiShot: (isDark) => `screenshots/tui-scores-${isDark ? 'dark' : 'light'}.png`,
    tuiLabel: 'TUI · 成绩分布',
    reverse: false
  },
  {
    id: 'feat-plan',
    number: '03 / 培养方案与考试倒计时',
    title: '毕业进度与考场座位，一并掌握。',
    desc: '与教务培养方案课组对齐，按已通过课程实时归集学分进度；临近考试自动计算倒计时，考场与座号清晰展示。',
    tags: ['课组学分核对', '考试倒计时', '考场与座号'],
    desktopShot: (isDark) => `screenshots/desktop-plan-${isDark ? 'dark' : 'light'}.png`,
    desktopLabel: '桌面端 · 培养方案',
    androidShot: (isDark) => `screenshots/android-exams-${isDark ? 'dark' : 'light'}.png`,
    androidLabel: 'Android · 考试日程',
    tuiShot: (isDark) => `screenshots/tui-plan-${isDark ? 'dark' : 'light'}.png`,
    tuiLabel: 'TUI · 培养方案',
    reverse: true
  },
  {
    id: 'feat-resources',
    number: '04 / 资料查找与教学公告',
    title: '常用表格与教务公告，离线也能查。',
    desc: '收录教务处公开下载栏目的 97 条资料索引，支持分类与标题搜索；同步展示教学公告与通知详情，重要安排不错过。',
    tags: ['9 个资料分类', '教务公告同步', '离线索引'],
    desktopShot: (isDark) => `screenshots/desktop-resources-${isDark ? 'dark' : 'light'}.png`,
    desktopLabel: '桌面端 · 资料查找',
    androidShot: (isDark) => `screenshots/android-notices-${isDark ? 'dark' : 'light'}.png`,
    androidLabel: 'Android · 教学公告',
    tuiShot: (isDark) => `screenshots/tui-notices-${isDark ? 'dark' : 'light'}.png`,
    tuiLabel: 'TUI · 教学公告',
    reverse: false
  },
  {
    id: 'feat-ai',
    number: '05 / 对话式 AI 教务助手',
    title: '用自然语言提问，也能安全改写课表。',
    desc: 'Android 端支持语音、打字与通知截图识别，生成确认卡片后写入本地覆盖层；桌面端与 TUI 共用只读工具集，学籍字段在离开进程前固定打码。',
    tags: ['只读函数调用', '截图识别加课', '学籍本地打码'],
    desktopShot: (isDark) => `screenshots/desktop-ai-${isDark ? 'dark' : 'light'}.png`,
    desktopLabel: '桌面端 · AI 对话助手',
    androidShot: (isDark) => `screenshots/android-ai-${isDark ? 'dark' : 'light'}.png`,
    androidLabel: 'Android · AI 对话助手',
    tuiShot: (isDark) => `screenshots/tui-chat-${isDark ? 'dark' : 'light'}.png`,
    tuiLabel: 'TUI · AI 对话抽屉',
    reverse: true
  },
  {
    id: 'feat-tui',
    number: '06 / 终端工作台与命令行',
    title: '不打开浏览器，也能完成全流程。',
    desc: '基于 Go 与 Charm 构建的 11 页卡片栅格终端客户端，支持半块真彩色验证码独立登录、三套主题与三档字形，并与桌面端共用本地缓存与 --json 命令行输出。',
    tags: ['独立登录同步', '半块字符验证码', '--json CLI'],
    cliMock: true,
    desktopLabel: 'BetterHRBUSTCLI · 命令行模式',
    androidShot: (isDark) => `screenshots/android-scores-${isDark ? 'dark' : 'light'}.png`,
    androidLabel: 'Android · 移动学业',
    tuiShot: (isDark) => `screenshots/tui-exams-${isDark ? 'dark' : 'light'}.png`,
    tuiLabel: 'TUI · 考试倒计时',
    reverse: false
  }
]

const taglineTokens = [
  '100%',
  '真实教务直连，',
  '数据只存本机。',
  '多端同一口径，',
  '从桌面端到终端都一样顺手。'
]

const platforms = [
  {
    name: 'Windows 桌面版',
    key: 'windows',
    logo: 'Windows_logo.svg',
    description: '独立桌面应用，内置本地反向代理与 BetterHRBUSTCLI / TUI，离线可查。',
    requirement: 'Windows 10 / 11 (x64 / ARM64)',
    primaryLabel: '下载安装版',
    pattern: /windows-setup\.exe$/i,
    fallbackHref: WINDOWS_SETUP,
    subLinks: [
      { label: '便携版 ZIP', pattern: /windows-portable\.zip$/i, fallback: WINDOWS_PORTABLE },
      { label: 'ARM64 安装版', pattern: /windows-arm64-setup\.exe$/i, fallback: WINDOWS_ARM64_SETUP },
      { label: 'ARM64 便携版', pattern: /windows-arm64-portable\.zip$/i, fallback: WINDOWS_ARM64_PORTABLE },
      { label: '全平台整合包', pattern: /desktop-all\.zip$/i, fallback: DESKTOP_ALL }
    ]
  },
  {
    name: 'Linux 桌面版',
    key: 'linux',
    logo: 'Linux_logo.svg',
    description: '提供 deb 与 rpm 双格式安装包，内置同源内核、本地代理与终端程序。',
    requirement: 'Debian / Ubuntu / Fedora / openSUSE · x86_64 / ARM64',
    primaryLabel: '下载全平台整合包',
    pattern: /desktop-all\.zip$/i,
    fallbackHref: DESKTOP_ALL,
    subLinks: [
      { label: '.deb 安装包', pattern: /linux-amd64\.deb$/i, fallback: LINUX_DEB },
      { label: '.rpm 安装包', pattern: /linux-x86_64\.rpm$/i, fallback: LINUX_RPM },
      { label: 'ARM64 .deb', pattern: /linux-arm64\.deb$/i, fallback: LINUX_ARM64_DEB },
      { label: 'ARM64 .rpm', pattern: /linux-aarch64\.rpm$/i, fallback: LINUX_ARM64_RPM }
    ]
  },
  {
    name: 'macOS 桌面版',
    key: 'macos',
    logo: 'Apple_logo.svg',
    description: 'mygo 原生桌面客户端，支持课表、成绩、考试、内置 WebView 与 betterhrbust:// 深链。',
    requirement: 'macOS 12+ · Apple Silicon',
    primaryLabel: '下载 pkg 安装包',
    pattern: /macos-arm64\.pkg$/i,
    fallbackHref: MACOS_PKG,
    subLinks: [
      { label: 'DMG 磁盘映像', pattern: /macos-arm64\.dmg$/i, fallback: MACOS_DMG },
      { label: '.app.zip', pattern: /macos-arm64\.app\.zip$/i, fallback: MACOS_APP_ZIP },
      { label: '全平台整合包', pattern: /desktop-all\.zip$/i, fallback: DESKTOP_ALL }
    ]
  },
  {
    name: 'Android 客户端',
    key: 'android',
    logo: 'Android_logo.svg',
    description: 'Kotlin + Compose 原生实现，支持实况上课提示、桌面小组件与对话式 AI 助手。',
    requirement: 'Android 11 及以上',
    primaryLabel: '下载 Android',
    pattern: /android.*\.apk$/i,
    fallbackHref: ANDROID_APK,
    subLinks: []
  },
  {
    name: 'iOS 客户端',
    key: 'ios',
    logo: 'App_Store_logo.svg',
    description: 'SwiftUI 原生实现，适配 iPhone、iPhone Duo 折叠屏与 iPad；通过 SideStore 自签安装。',
    requirement: 'iOS 26.0 及以上 · 需自签安装',
    primaryLabel: '查看 iOS 安装文档',
    isInternalDoc: true,
    href: IOS_DOCS_HASH,
    subLinks: []
  },
  {
    name: '油猴脚本',
    key: 'userscript',
    logo: 'Tampermonkey_logo.svg',
    description: '无需额外安装程序，在原教务网站中自动接管界面并切换为现代工作台。',
    requirement: 'Edge / Chrome + Tampermonkey',
    primaryLabel: '安装脚本',
    fallbackHref: USERSCRIPT,
    subLinks: []
  }
]

const faqs = [
  {
    q: '校外无法直接访问教务在线怎么办？',
    a: 'BetterHRBUST 直接连接学校官方教务系统，不经过第三方中转服务器。在校外使用时，请先连接哈尔滨理工大学校园 VPN 或校园 WebVPN。'
  },
  {
    q: '我的学号、密码和成绩数据会上传到哪里吗？',
    a: '不会。所有教务凭据与缓存数据仅保存在你的本机设备中（如桌面端与 TUI 共用的 storage.json）。即使启用自选 AI 助手，学籍敏感字段也会在离开进程前进行本地打码。'
  },
  {
    q: 'Linux 用户应该下载哪个安装包？',
    a: 'Debian、Ubuntu 及衍生发行版可下载 .deb 安装包；Fedora、RHEL 或 openSUSE 可下载 .rpm 安装包。也可以直接下载全平台整合包，解压后按需安装。'
  },
  {
    q: 'TUI 终端界面需要重新登录吗？',
    a: '不需要记住先后顺序。TUI 与桌面端共用同一份本地缓存与会话状态；也可以直接在终端第 9 页通过半块真彩色验证码独立登录并全量同步。'
  },
  {
    q: '为什么桌面端和 TUI 需要单独接入 AI API Key？',
    a: '项目本身不提供公共模型代理服务，你可以填入 DeepSeek、OpenAI 或本地 Ollama 等兼容接口。桌面端通过本地服务直接调用，密钥不会上传至任何第三方服务器。'
  },
  {
    q: '教学评价助手会自动盲目提交吗？',
    a: '不会。所有评分等级与评语均由你预先配置并确认后才逐门提交；每门课都会重新抓取隐藏字段并核对返回结果，出现结构异常或重复记录会立即停止。'
  }
]

function resolveAssetUrl(pattern, fallback) {
  const matched = release.value?.assets?.find((item) => pattern.test(item.name))
  if (matched?.browser_download_url) return matched.browser_download_url
  if (!release.value) return fallback
  // 已拿到最新版本但该附件未在列表中：回退到该版本的 Release 页面，避免链接 404
  return release.value.html_url || fallback
}

function downloadPrimary(platform) {
  if (platform.key === 'userscript') return USERSCRIPT
  if (platform.isInternalDoc) return platform.href
  if (platform.isRepoDoc) return platform.fallbackHref
  return resolveAssetUrl(platform.pattern, platform.fallbackHref || `${RELEASES}/latest`)
}

function downloadSub(link) {
  return resolveAssetUrl(link.pattern, link.fallback)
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
  let current = tocItems[0].id

  for (const { id } of tocItems) {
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
  <a class="skip-link" href="#main">跳转到内容</a>

  <header class="site-header">
    <a class="brand" href="#">
      <img :src="logo" alt="BetterHRBUST 图标" width="28" height="28" />
      BetterHRBUST
    </a>
    <nav aria-label="主要导航">
      <a href="#overview" class="hide-mobile">功能</a>
      <a href="#downloads">下载</a>
      <a href="#faq" class="hide-mobile">FAQ</a>
      <a href="#guide" class="hide-mobile">使用指南</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">GitHub ↗</a>
      <button
        class="theme-toggle"
        :aria-label="dark ? '切换浅色主题' : '切换深色主题'"
        @click="toggleTheme"
      >
        {{ dark ? '☾' : '☼' }}
      </button>
    </nav>
  </header>

  <!-- 宽屏右侧悬浮目录 -->
  <aside class="page-toc" :class="{ 'is-visible': showToc }" aria-label="页面目录">
    <div class="toc-heading">页面目录</div>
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
    aria-label="打开页面目录"
    :aria-expanded="tocOpen ? 'true' : 'false'"
    @click="openTocOverlay"
  >
    <span class="toc-fab-icon" aria-hidden="true">
      <i></i><i></i><i></i>
    </span>
    <span>目录</span>
  </button>

  <!-- 响应式全屏覆盖式目录浮层 -->
  <div
    class="toc-overlay"
    :class="{ 'is-open': tocOpen }"
    :aria-hidden="tocOpen ? 'false' : 'true'"
    role="dialog"
    aria-modal="true"
    aria-label="页面目录导航"
    @click.self="closeTocOverlay"
  >
    <div class="toc-overlay-panel">
      <div class="toc-overlay-head">
        <span class="toc-overlay-title">页面目录</span>
        <button
          type="button"
          class="toc-overlay-close"
          aria-label="关闭页面目录"
          @click="closeTocOverlay"
        >
          关闭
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
        <span class="eyebrow">为哈理工的每一天</span>
        <h1 id="hero-title" aria-label="BetterHRBUST">
          <span v-for="(letter, index) in letters" :key="index" class="hero-letter" aria-hidden="true">{{ letter }}</span>
        </h1>
        <p class="hero-tagline">教务日常，清晰有序。</p>
        <p class="hero-description">
          课表、成绩 GPA、考试日程与 AI 教务助手，都在你熟悉的地方。<br />
          覆盖 Windows / macOS / Linux 桌面端、Android / iOS 原生端、终端界面及油猴脚本。
        </p>
        <div class="hero-actions">
          <a class="button primary" href="#downloads">立即下载 ↗</a>
          <a class="button quiet" href="#guide">使用指南</a>
          <a class="button quiet" :href="GITHUB_REPO" target="_blank" rel="noopener">GitHub 仓库 ↗</a>
        </div>
        <div class="hero-meta">
          <span>开源 · MIT</span>
          <span>Windows · macOS · Linux / Android · iOS / TUI / 油猴</span>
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
        向下探索
      </a>
    </section>

    <section id="features" class="features section-container">
      <!-- 概览：三端同屏 -->
      <div id="overview" class="overview-row">
        <div class="section-heading">
          <span class="eyebrow">概览工作台</span>
          <h2>重要的事，<br />一眼就看清。</h2>
          <p>
            GPA、培养方案学分进度、今日剩余课程与近期考试一屏掌握。
            桌面端、Android 与终端界面均使用脱敏示例数据实机渲染采集。
          </p>
          <div class="tags">
            <span>多端同一口径</span>
            <span>本地缓存优先</span>
            <span>虚构示例数据</span>
          </div>
        </div>
        <div class="workspace-preview tri-preview">
          <div class="platform-frame app-preview">
            <div class="frame-label">
              <span>Windows · Linux 桌面端</span>
              <span class="frame-badge">Native MD3E</span>
            </div>
            <button
              type="button"
              class="shot-trigger"
              aria-label="放大查看桌面端概览截图"
              @click="openLightbox('Windows · Linux 桌面端 · 概览工作台', `screenshots/desktop-dashboard-${dark ? 'dark' : 'light'}.png`, '桌面端概览工作台示例截图', $event)"
            >
              <div class="shot-media desktop-media">
                <img
                  :src="asset(`screenshots/desktop-dashboard-${dark ? 'dark' : 'light'}.png`)"
                  alt="桌面端概览工作台，使用虚构示例数据"
                  loading="lazy"
                />
              </div>
            </button>
          </div>
          <div class="tri-subgrid">
            <div class="shot-card">
              <div class="frame-label">
                <span>Android 原生端</span>
                <span class="frame-badge">Compose</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                aria-label="放大查看 Android 概览截图"
                @click="openLightbox('Android 原生端 · 概览工作台', `screenshots/android-dashboard-${dark ? 'dark' : 'light'}.png`, 'Android 概览工作台示例截图', $event)"
              >
                <div class="shot-media phone-media">
                  <img
                    :src="asset(`screenshots/android-dashboard-${dark ? 'dark' : 'light'}.png`)"
                    alt="Android 概览工作台，使用虚构示例数据"
                    loading="lazy"
                  />
                </div>
              </button>
            </div>
            <div class="shot-card">
              <div class="frame-label">
                <span>TUI 终端界面</span>
                <span class="frame-badge">Bubble Tea</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                aria-label="放大查看 TUI 概览截图"
                @click="openLightbox('TUI 终端界面 · 概览工作台', `screenshots/tui-dashboard-${dark ? 'dark' : 'light'}.png`, 'TUI 终端概览工作台示例截图', $event)"
              >
                <div class="shot-media tui-media">
                  <img
                    :src="asset(`screenshots/tui-dashboard-${dark ? 'dark' : 'light'}.png`)"
                    alt="TUI 终端概览工作台，使用虚构示例数据"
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
            <div v-if="feat.cliMock" class="cli-mock" aria-label="BetterHRBUSTCLI 命令行模拟输出">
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
              :aria-label="`放大查看 ${feat.desktopLabel}`"
              @click="openLightbox(feat.desktopLabel, feat.desktopShot(dark), `${feat.desktopLabel} 示例截图`, $event)"
            >
              <div class="shot-media desktop-media">
                <img
                  :src="asset(feat.desktopShot(dark))"
                  :alt="`${feat.desktopLabel}，使用虚构示例数据`"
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
                :aria-label="`放大查看 ${feat.androidLabel}`"
                @click="openLightbox(feat.androidLabel, feat.androidShot(dark), `${feat.androidLabel} 示例截图`, $event)"
              >
                <div class="shot-media phone-media">
                  <img
                    :src="asset(feat.androidShot(dark))"
                    :alt="`${feat.androidLabel}，使用虚构示例数据`"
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
                :aria-label="`放大查看 ${feat.tuiLabel}`"
                @click="openLightbox(feat.tuiLabel, feat.tuiShot(dark), `${feat.tuiLabel} 示例截图`, $event)"
              >
                <div class="shot-media tui-media">
                  <img
                    :src="asset(feat.tuiShot(dark))"
                    :alt="`${feat.tuiLabel}，使用虚构示例数据`"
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
          <span class="feature-number">07 / iOS 原生多形态</span>
          <h3>从口袋到桌面，一脉相承的原生体验。</h3>
          <p>
            基于 SwiftUI 与 iOS 26 / 27 自适应布局构建，同时适配 iPhone、iPhone Duo 折叠屏（展开 / 折叠双态）与 iPad 横屏分栏。
            Release 包物理剔除全部演示数据，支持通过 SideStore 自签安装。
          </p>
          <div class="tags">
            <span>iPhone</span>
            <span>iPhone Duo 折叠屏</span>
            <span>iPad 横屏适配</span>
            <span>SideStore 自签</span>
          </div>
          <a class="text-link ios-doc-link" :href="IOS_DOCS_HASH">查看 iOS 自签安装文档 →</a>
        </div>

        <div class="ios-gallery-stack">
          <!-- 第一行：iPhone Duo 展开态 & 折叠态并排 -->
          <div class="platform-frame app-preview">
            <div class="frame-label">
              <span>iPhone Duo · 展开态 &amp; 折叠态</span>
              <span class="frame-badge">Foldable</span>
            </div>
            <div class="ios-duo-pair">
              <button
                type="button"
                class="shot-trigger ios-duo-open-slot"
                aria-label="放大查看 iPhone Duo 展开态概览"
                @click="openLightbox('iPhone Duo 展开态 · 概览', iosGallery.duoOpen, 'iPhone Duo 展开态概览示例截图', $event)"
              >
                <div class="shot-media ios-duo-media">
                  <img :src="asset(iosGallery.duoOpen)" alt="iPhone Duo 展开态概览，使用虚构示例数据" loading="lazy" />
                </div>
                <span class="ios-pair-caption">展开态 · 概览</span>
              </button>
              <button
                type="button"
                class="shot-trigger ios-duo-closed-slot"
                aria-label="放大查看 iPhone Duo 折叠态课程表"
                @click="openLightbox('iPhone Duo 折叠态 · 课程表', iosGallery.duoClosed, 'iPhone Duo 折叠态课程表示例截图', $event)"
              >
                <div class="shot-media ios-duo-closed-media">
                  <img :src="asset(iosGallery.duoClosed)" alt="iPhone Duo 折叠态课程表，使用虚构示例数据" loading="lazy" />
                </div>
                <span class="ios-pair-caption">折叠态 · 课程表</span>
              </button>
            </div>
          </div>

          <!-- 第二行：iPhone + iPad 横屏 -->
          <div class="ios-row-2">
            <div class="shot-card">
              <div class="frame-label">
                <span>iPhone · 学业</span>
                <span class="frame-badge">iPhone</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                aria-label="放大查看 iPhone 学业"
                @click="openLightbox('iPhone · 学业', iosGallery.iphone, 'iPhone 学业示例截图', $event)"
              >
                <div class="shot-media ios-portrait-media">
                  <img :src="asset(iosGallery.iphone)" alt="iPhone 学业，使用虚构示例数据" loading="lazy" />
                </div>
              </button>
            </div>
            <div class="shot-card">
              <div class="frame-label">
                <span>iPad 横屏 · 概览</span>
                <span class="frame-badge">iPad Landscape</span>
              </div>
              <button
                type="button"
                class="shot-trigger"
                aria-label="放大查看 iPad 横屏概览"
                @click="openLightbox('iPad 横屏 · 概览', iosGallery.ipad, 'iPad 横屏概览示例截图', $event)"
              >
                <div class="shot-media ios-ipad-media">
                  <img :src="asset(iosGallery.ipad)" alt="iPad 横屏概览，使用虚构示例数据" loading="lazy" />
                </div>
              </button>
            </div>
          </div>
        </div>
      </article>
    </section>

    <!-- B11 强制核心主张逐词揭示区 -->
    <section id="tagline-reveal" class="tagline-reveal" aria-label="核心主张">
      <div class="tagline-reveal-inner">
        <span class="eyebrow">设计原则</span>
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
      <span class="eyebrow">从这里开始</span>
      <h2>选一个你习惯的方式。</h2>
      <p class="section-subtitle">{{ version }} · {{ releaseSource === 'mirror' ? '经国内加速通道分发，源站为 GitHub Release' : 'macOS 与 iOS 将随 v2.2.0 Release 同步发布' }}</p>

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
              {{ platform.primaryLabel }} ↗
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
                {{ sub.label }}
              </a>
            </div>
          </div>
        </article>
      </div>

      <p class="download-note">
        终端界面（TUI）与命令行工具已随 Windows / macOS / Linux 桌面包附带，源码构建见
        <a :href="`${GITHUB_REPO}/tree/main/tui#readme`" target="_blank" rel="noopener">GitHub tui/ 目录</a>
        ；更多历史版本与更新内容：<a :href="RELEASES" target="_blank" rel="noopener">查看全部发行版</a>
      </p>
    </section>

    <!-- 常见问题 FAQ -->
    <section id="faq" class="faq-section section-container">
      <span class="eyebrow">常见问题</span>
      <h2>使用前你可能想了解的事。</h2>
      <div class="faq-grid">
        <details v-for="item in faqs" :key="item.q" class="faq-item">
          <summary>{{ item.q }}</summary>
          <p>{{ item.a }}</p>
        </details>
      </div>
    </section>

    <!-- 三步使用指南 -->
    <section id="guide" class="guide-section section-container">
      <span class="eyebrow">第一次使用</span>
      <h2>三步，回到你的校园日常。</h2>
      <ol>
        <li>
          <span>01</span>
          <div>
            <h3>选择客户端</h3>
            <p>下载 Windows、macOS、Linux（deb / rpm）或 Android 版本；iOS 用户请前往 <a :href="IOS_DOCS_HASH" class="inline-doc-link">iOS 安装文档</a> 使用 SideStore 自签安装；终端用户可使用随桌面包附带的 TUI。</p>
          </div>
        </li>
        <li>
          <span>02</span>
          <div>
            <h3>连接并登录</h3>
            <p>使用教务学号、密码与验证码登录（TUI 支持半块真彩色验证码直接渲染）。校外访问时请先连接校园网或学校 VPN。</p>
          </div>
        </li>
        <li>
          <span>03</span>
          <div>
            <h3>同步后，离线查看</h3>
            <p>登录成功后一次性同步数据并保存在本地，日常切换页面零等待；评教与 AI 助手均需你主动确认后执行。</p>
          </div>
        </li>
      </ol>
      <a class="text-link" :href="`${GITHUB_REPO}#readme`" target="_blank" rel="noopener">阅读完整使用说明 ↗</a>
    </section>

    <section class="closing section-container">
      <h2>把注意力，留给学习。</h2>
      <p>
        BetterHRBUST 是开源的第三方教务客户端，非学校官方产品。<br />
        欢迎一起改进，也欢迎反馈你遇到的问题。
      </p>
      <a class="button primary" :href="`${GITHUB_REPO}/issues`" target="_blank" rel="noopener">反馈与建议 ↗</a>
    </section>
  </main>

  <footer class="site-footer">
    <div class="footer-main">
      <span>BetterHRBUST</span>
      <a href="https://opensource.org/license/mit" target="_blank" rel="noopener">MIT License ↗</a>
      <a href="https://github.com/Glassous/BetterHRBUST/graphs/contributors?all=1" target="_blank" rel="noopener">项目贡献者 ↗</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">GitHub ↗</a>
      <a href="#">回到顶部 ↑</a>
    </div>
    <div class="footer-beian">
      <a href="https://beian.miit.gov.cn/" target="_blank" rel="noopener noreferrer">
        粤ICP备2026170015号
      </a>
      <a
        href="https://beian.mps.gov.cn/#/query/webSearch"
        target="_blank"
        rel="noopener noreferrer"
        class="beian-gongan"
      >
        <img :src="asset('beian-gongan.png')" alt="公安联网备案图标" width="16" height="16" />
        <span>粤公网安备 44011802001668号</span>
      </a>
    </div>
  </footer>

  <button type="button" class="back-to-top" aria-label="回到顶部" @click="scrollToTop">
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
    :aria-label="lightboxData.title || '客户端截图预览'"
    @cancel.prevent="closeLightbox"
    @click="onDialogClick"
  >
    <div class="lightbox-head">
      <span>{{ lightboxData.title }}</span>
      <button type="button" class="lightbox-close" @click="closeLightbox">关闭</button>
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
