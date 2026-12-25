<script setup>
import { computed } from 'vue'
import {
  FALLBACK_RELEASE_PAGE,
  FALLBACK_RELEASE_TAG,
  GITHUB_REPO,
  IOS_IPA,
  RELEASES
} from '../links.js'

const props = defineProps({
  dark: { type: Boolean, default: false },
  release: { type: Object, default: null },
  releaseSource: { type: String, default: 'fallback' }
})

const emit = defineEmits(['toggle-theme'])

const logo = `${import.meta.env.BASE_URL}BetterHRBUST.png`
const asset = (name) => `${import.meta.env.BASE_URL}${name}`

const ipaAsset = computed(() =>
  props.release?.assets?.find((item) => /\.ipa$/i.test(item.name)) || null
)

const displayVersion = computed(() => props.release?.tag_name || FALLBACK_RELEASE_TAG)

const ipaDownloadUrl = computed(() => {
  if (ipaAsset.value?.browser_download_url) return ipaAsset.value.browser_download_url
  return IOS_IPA
})

const releasePageUrl = computed(() => {
  if (props.release?.html_url) return props.release.html_url
  return FALLBACK_RELEASE_PAGE
})

const isPendingRelease = computed(() => !ipaAsset.value)

const steps = [
  {
    num: '01',
    title: '准备安装环境',
    desc: '准备一台运行 iOS 26.0 及以上的 iPhone 或 iPad（支持 iPhone、iPhone Duo 折叠屏与 iPad），一个你自己的免费 Apple ID，以及一台 Windows 或 macOS 电脑（仅首次配对 SideStore 时需要）。'
  },
  {
    num: '02',
    title: '下载未签名 .ipa 安装包',
    desc: '点击页面上方「下载未签名 IPA」按钮，将 BetterHRBUST 的未签名 Release 安装包保存到手机「文件」应用。无需付费开发者账号，安装包本身不包含任何模拟数据或演示入口。'
  },
  {
    num: '03',
    title: '安装并配对 SideStore',
    desc: '按 SideStore 官方文档在电脑端安装 AltServer / iloader，并将 SideStore 安装到 iPhone/iPad。使用你的免费 Apple ID 完成首次登录与设备配对（生成 pairing file），确保电脑端与手机完成绑定。'
  },
  {
    num: '04',
    title: '启用本地 VPN 并导入 .ipa',
    desc: '在手机上开启 SideStore 所需的本地 VPN（如 LocalDevVPN / WireGuard 配置），打开 SideStore → My Apps → 点击左上角「+」号，选择刚下载的 BetterHRBUST 未签名 .ipa，等待设备端自动签名并安装完成。'
  },
  {
    num: '05',
    title: '登录教务并开始使用',
    desc: '在主屏幕打开 BetterHRBUST。校内可直接使用「校园网直连」登录；校外请在登录页切换到「校外 aTrust」通道完成统一身份认证。'
  }
]

const faqs = [
  {
    q: '为什么不直接上架 App Store？',
    a: '目前暂未具备上架 App Store 的条件，因此通过 GitHub Actions 在 macOS 环境编译未签名 Release .ipa，供同学使用 SideStore 自签安装。所有构建流程均公开透明，可在 GitHub 仓库查看。'
  },
  {
    q: '需要提供我的 Apple ID 给开发者吗？',
    a: '完全不需要。你的 Apple ID 仅在你自己的设备上由 SideStore 用于本地重签名与续签，开发者不会接触任何账号、密码或证书信息。'
  },
  {
    q: '免费 Apple ID 有哪些限制？',
    a: '免费账号签名的应用每 7 天需要续签一次（在 SideStore 中开启本地 VPN 后点击 Refresh 即可，无需再连电脑）；同时每个免费账号最多激活 3 个侧载 App（SideStore 自身通常占 1 个，剩余 2 个槽位）。'
  },
  {
    q: '以后更新新版本会丢失课表和登录状态吗？',
    a: '不会。只要使用同一个 Apple ID 在 SideStore 中直接导入新版 .ipa 覆盖安装，本地缓存与 Keychain 数据都会保留。如果卸载重装或更换 Apple ID，则需要重新登录同步。'
  },
  {
    q: '安装时提示链接 404 或暂无文件怎么办？',
    a: 'v2.2.0 正式发布后，本页下载按钮会自动指向对应 Release（或国内加速通道）的未签名 .ipa 附件。若版本正在打包发布中，请稍后再访问本页或前往 GitHub Releases 查看进度。'
  },
  {
    q: '隐私与安全性如何保障？',
    a: 'Release 打包阶段已在编译器层面物理剔除全部模拟数据与调试入口，并在 CI 中进行二进制扫描校验。你的学籍数据、密码与自选 AI API Key 仅保存在本机 Keychain 与本地缓存中。'
  }
]
</script>

<template>
  <a class="skip-link" href="#docs-main">跳转到内容</a>

  <header class="site-header">
    <a class="brand" href="#/">
      <img :src="logo" alt="BetterHRBUST 图标" width="28" height="28" />
      BetterHRBUST
    </a>
    <nav aria-label="文档导航">
      <a href="#/">← 返回主页</a>
      <a href="#downloads" class="hide-mobile">全部下载</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">GitHub ↗</a>
      <button
        class="theme-toggle"
        :aria-label="dark ? '切换浅色主题' : '切换深色主题'"
        @click="emit('toggle-theme')"
      >
        {{ dark ? '☾' : '☼' }}
      </button>
    </nav>
  </header>

  <main id="docs-main" class="docs-page section-container">
    <section class="docs-hero">
      <div class="docs-hero-copy">
        <span class="eyebrow">iOS 安装文档 · SideStore 自签指南</span>
        <h1>在 iPhone 与 iPad 上<br />安装 BetterHRBUST。</h1>
        <p class="docs-lead">
          BetterHRBUST iOS 端基于原生 SwiftUI 构建，支持 iPhone、iPhone Duo 折叠屏与 iPad。因暂未上架 App Store，
          目前提供<strong>未签名 Release .ipa</strong>，通过 SideStore 在本机自签安装。
        </p>

        <div class="docs-meta-pills">
          <span>目标版本：{{ displayVersion }}</span>
          <span>系统要求：iOS 26.0+</span>
          <span>签名方式：SideStore / AltStore</span>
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
            <h2>未签名 IPA 下载</h2>
            <small>
              {{
                isPendingRelease
                  ? `预备指向 ${displayVersion} Release（发布后自动生效）`
                  : props.releaseSource === 'mirror'
                    ? `${displayVersion} · 经国内加速通道分发`
                    : `${displayVersion} · 来自 GitHub Release`
              }}
            </small>
          </div>
        </div>

        <p class="docs-card-note">
          此文件为未签名 <code>.ipa</code>，直接点击无法在 Safari 内安装，
          请保存后按下方步骤导入 SideStore 完成签名。
        </p>

        <div class="docs-card-actions">
          <a
            class="button primary"
            :href="ipaDownloadUrl"
            target="_blank"
            rel="noopener"
          >
            下载未签名 IPA ({{ displayVersion }}) ↗
          </a>
          <a
            class="button quiet"
            :href="releasePageUrl"
            target="_blank"
            rel="noopener"
          >
            查看 {{ displayVersion }} Release 页面 ↗
          </a>
        </div>

        <div class="docs-card-links">
          <a href="https://sidestore.io/" target="_blank" rel="noopener noreferrer">
            SideStore 官网 ↗
          </a>
          <a :href="RELEASES" target="_blank" rel="noopener noreferrer">
            历史版本 ↗
          </a>
        </div>
      </aside>
    </section>

    <section class="docs-section" aria-labelledby="docs-steps-title">
      <span class="eyebrow">安装步骤</span>
      <h2 id="docs-steps-title">五步完成自签安装。</h2>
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
      <span class="eyebrow">常见问题</span>
      <h2 id="docs-faq-title">自签与续签注意事项。</h2>
      <div class="faq-grid">
        <details v-for="item in faqs" :key="item.q" class="faq-item">
          <summary>{{ item.q }}</summary>
          <p>{{ item.a }}</p>
        </details>
      </div>
    </section>

    <section class="docs-bottom-nav">
      <a class="button quiet" href="#/">← 返回主页查看全端功能</a>
      <a class="button secondary" :href="`${GITHUB_REPO}/issues`" target="_blank" rel="noopener">
        遇到问题？提交反馈 ↗
      </a>
    </section>
  </main>

  <footer class="site-footer">
    <div class="footer-main">
      <span>BetterHRBUST</span>
      <a href="#/">返回主页</a>
      <a href="https://opensource.org/license/mit" target="_blank" rel="noopener">MIT License ↗</a>
      <a :href="GITHUB_REPO" target="_blank" rel="noopener">GitHub ↗</a>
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
</template>
