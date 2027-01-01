<script setup lang="ts">
import ScenicHeaderBanner from './ScenicHeaderBanner.vue'
import defaultAndroidQr from '../assets/android-qr-2.0.0.png'

withDefaults(
  defineProps<{
    fromVersion?: string
    toVersion?: string
    badgeText?: string
    title: string
    subtitle: string
    scenicHeight?: number
    qrUrl?: string
    platforms?: string[]
  }>(),
  {
    fromVersion: 'v1.9.1',
    toVersion: 'v2.0.0',
    badgeText: '版本更新',
    scenicHeight: 336,
    qrUrl: defaultAndroidQr,
    platforms: () => ['Windows', 'Linux', 'Android', 'Web', '油猴', 'TUI']
  }
)
</script>

<template>
  <div class="poster-sheet relative flex h-[1600px] w-[1200px] flex-col justify-between overflow-hidden bg-[#eef3fb] px-[36px] pb-[26px] pt-[28px] text-[#0f172a]">
    <!-- 背景层：柔和光斑 + 细点阵网格 -->
    <div class="pointer-events-none absolute inset-0">
      <div class="absolute inset-0 bg-[linear-gradient(165deg,#f8faff_0%,#eef3fb_58%,#e6edf9_100%)]" />
      <div class="absolute -right-[160px] top-[340px] h-[640px] w-[640px] bg-[radial-gradient(closest-side,rgba(59,130,246,0.12),rgba(59,130,246,0))]" />
      <div class="absolute -bottom-[200px] left-[60px] h-[620px] w-[620px] bg-[radial-gradient(closest-side,rgba(99,102,241,0.11),rgba(99,102,241,0))]" />
      <div
        class="absolute inset-0 opacity-45 [background-image:radial-gradient(rgba(15,23,42,0.08)_1px,transparent_1px)] [background-size:24px_24px]"
      />
    </div>

    <!-- 1. 顶部：高画幅风景岛（圆角含左下角/右下角 + 内部底部功能介绍卡片） -->
    <ScenicHeaderBanner
      :width="1128"
      :scenic-height="scenicHeight"
      :from-version="fromVersion"
      :to-version="toVersion"
      :badge-text="badgeText"
      :title="title"
      :subtitle="subtitle"
    >
      <template #header-right>
        <slot name="header-right" />
      </template>
      <template #bottom>
        <slot name="banner-bottom" />
      </template>
    </ScenicHeaderBanner>

    <!-- 2. 中部：其余新功能与实景素材区 -->
    <main class="relative z-10 flex flex-1 flex-col gap-[14px] py-[14px]">
      <slot />
    </main>

    <!-- 3. 底部：全平台覆盖 + 下载指引与二维码 -->
    <footer
      class="relative z-10 flex items-center justify-between gap-6 rounded-[22px] border border-white/95 bg-white/90 px-6 py-3.5 shadow-[0_14px_34px_-22px_rgba(15,23,42,0.28)]"
    >
      <div class="min-w-0 flex-1">
        <div class="flex flex-wrap items-center gap-2">
          <span class="text-[12.5px] font-bold text-[#475569]">全端同步支持</span>
          <span
            v-for="plat in platforms"
            :key="plat"
            class="rounded-full bg-[#eef3fb] px-3 py-1 text-[12px] font-bold text-[#1e3a8a] ring-1 ring-inset ring-blue-900/[0.08]"
          >
            {{ plat }}
          </span>
        </div>
        <slot name="footer-links">
          <div class="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-[12.5px] font-medium text-[#475569]">
            <div class="flex items-center gap-1.5">
              <span class="font-bold text-[#0f172a]">项目官网：</span>
              <code class="rounded bg-blue-900/[0.06] px-2 py-0.5 font-mono text-[12px] font-bold text-[#1d4ed8]">
                https://betterhrbust.kamisato.top
              </code>
            </div>
            <div class="flex items-center gap-1.5">
              <span class="font-bold text-[#0f172a]">Releases：</span>
              <code class="rounded bg-slate-900/[0.05] px-2 py-0.5 font-mono text-[12px] font-semibold text-[#334155]">
                github.com/Glassous/BetterHRBUST/releases
              </code>
            </div>
          </div>
        </slot>
      </div>

      <div class="flex shrink-0 items-center gap-3.5 border-l border-slate-900/[0.08] pl-5">
        <slot name="footer-qr">
          <div class="text-right">
            <div class="text-[13.5px] font-extrabold text-[#0f172a]">扫码下载 Android 版</div>
            <div class="mt-0.5 text-[11.5px] font-medium text-[#64748b]">{{ toVersion }} · 覆盖安装保留缓存</div>
          </div>
          <img
            :src="qrUrl"
            alt="Android 下载二维码"
            class="h-[68px] w-[68px] rounded-[12px] border border-slate-900/[0.08] bg-white p-1"
          />
        </slot>
      </div>
    </footer>
  </div>
</template>
