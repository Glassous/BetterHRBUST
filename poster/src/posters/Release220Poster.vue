<script setup lang="ts">
// v2.1.0 → v2.2.0 版本更新海报（1200 × 1600，竖屏 3:4）
// 重点：aTrust 2.0 校外免客户端访问、macOS 原生桌面端、iOS / iPadOS 原生 SwiftUI 客户端首发
import ScenicPosterShell from '../components/ScenicPosterShell.vue'
import androidQr220 from '../assets/android-qr-2.2.0.png'

const asset = (name: string) => `${import.meta.env.BASE_URL}${name}`
const iosAcademicShot = asset('ios-academic-light.png')
const iosTimetableShot = asset('ios-timetable-light.png')
const ipadTimetableShot = asset('ios-ipad-landscape-timetable-light.png')
const iosDuoClosedShot = asset('ios-duo-closed-dashboard-light.png')
const appleLogo = asset('Apple_logo.svg')

const atrustSteps = [
  {
    step: '01',
    title: '统一内置浏览器登录',
    desc: '移除易失效的旧版内置表单，全端统一通过内置浏览器认证并自动跳转教务在线获取有效会话'
  },
  {
    step: '02',
    title: '记住凭据 · 自动填充',
    desc: '自动记住并回填学号、密码与手机号，校外重连无需重复输入，认证流程更省心'
  },
  {
    step: '03',
    title: '冷启动校验 · 自动回退',
    desc: '启动时自动核验令牌有效性；失效或未连接自动清理缓存并切回直连，杜绝误显已连接'
  }
]

const newFeatures = [
  {
    index: '01',
    badge: 'macOS · Apple Silicon',
    title: '原生 macOS 桌面端正式上线',
    desc: '采用 Go 原生桌面架构打造，补齐 macOS 构建、深链与自动化打包；内置浏览器默认中文环境，支持 Ctrl+V 快捷粘贴。'
  },
  {
    index: '02',
    badge: 'iOS / iPadOS · 自签',
    title: '原生 SwiftUI 苹果客户端首发',
    desc: '对齐 Android 核心体验，覆盖课表（周 / 日 / 课）、成绩、考试、AI 助手与评教，适配 iPad 分栏布局并产出未签名 IPA。'
  },
  {
    index: '03',
    badge: 'Android · 小部件与动效',
    title: '独立双日课表小部件',
    desc: '新增「今日 + 明日」独立双日课表小部件，同屏查看次日课程；设置弹层接入悬浮动画与高度过渡。'
  },
  {
    index: '04',
    badge: '全端 · 稳定性加固',
    title: '会话隔离与交互细节全面打磨',
    desc: '隔离网关与教务 Cookie，区分 VPN 与教务登录过期提示；修复桌面端当天考试结束卡片状态与 Android 弹层退场动画。'
  }
]

const platforms = ['iOS', 'iPadOS', 'macOS', 'Windows', 'Linux', 'Android', 'Web', 'TUI']
</script>

<template>
  <ScenicPosterShell
    from-version="v2.1.0"
    to-version="v2.2.0"
    badge-text="重磅更新"
    title="aTrust · macOS · iOS"
    subtitle="全端免客户端校外直连教务，原生 macOS 桌面端与 SwiftUI 苹果客户端正式上线"
    :scenic-height="390"
    :qr-url="androidQr220"
    :platforms="platforms"
  >
    <template #header-right>
      <div
        class="flex items-center gap-3 rounded-[16px] border border-white/25 bg-[#0c182b]/45 px-4 py-2.5 text-right text-white backdrop-blur-sm"
      >
        <img :src="appleLogo" alt="Apple" class="h-7 w-7 brightness-0 invert" />
        <div>
          <div class="text-[11px] font-bold uppercase tracking-[0.14em] text-white/75">Release 2.2.0</div>
          <div class="mt-0.5 text-[14px] font-extrabold">苹果生态 · 校外直连</div>
        </div>
      </div>
    </template>

    <!-- 风景卡片内部底部：无缝嵌入「aTrust 2.0 校外免客户端访问」核心亮点 -->
    <template #banner-bottom>
      <div class="border-t border-white/[0.16] pt-[18px]">
        <div class="flex items-center justify-between gap-4">
          <div class="flex items-center gap-2.5">
            <span class="rounded-full bg-[#38bdf8] px-3 py-1 text-[11.5px] font-black text-[#082f49]">
              核心升级
            </span>
            <h2 class="text-[26px] font-black tracking-[-0.02em] text-white">
              哈理工 aTrust 2.0 校外免客户端访问
            </h2>
          </div>

          <span class="rounded-full border border-white/20 bg-white/[0.10] px-3.5 py-1 text-[12px] font-bold text-white/90">
            Android · 桌面端 · iOS · TUI
          </span>
        </div>

        <div class="mt-3 grid grid-cols-3 gap-3">
          <div
            v-for="item in atrustSteps"
            :key="item.step"
            class="rounded-[16px] border border-white/[0.14] bg-white/[0.08] px-4 py-3"
          >
            <div class="flex items-center gap-2">
              <span
                class="inline-flex h-5 w-5 items-center justify-center rounded-full bg-white text-[11px] font-black text-[#0f2544]"
              >
                {{ item.step }}
              </span>
              <span class="text-[14.5px] font-extrabold text-white">{{ item.title }}</span>
            </div>
            <p class="mt-1.5 text-[12px] font-medium leading-[1.48] text-white/80">
              {{ item.desc }}
            </p>
          </div>
        </div>

        <!-- 模式与安装指引条 -->
        <div
          class="mt-3 flex items-center justify-between gap-4 rounded-[14px] border border-sky-300/30 bg-sky-400/[0.14] px-4 py-2"
        >
          <div class="flex items-center gap-2.5 text-[12.5px] font-semibold text-sky-100">
            <span class="shrink-0 rounded-full bg-[#38bdf8] px-2.5 py-0.5 text-[11px] font-black text-[#082f49]">
              灵活切换
            </span>
            <span>
              支持 <strong class="font-extrabold text-white">校园网直连</strong> /
              <strong class="font-extrabold text-white">校外 aTrust</strong> /
              <strong class="font-extrabold text-white">自定义地址</strong>，命令行 TUI 同步新增
              <code class="rounded bg-white/15 px-1.5 py-0.5 font-mono text-[11.5px] font-bold text-sky-200">--atrust</code>
            </span>
          </div>
          <span class="shrink-0 font-mono text-[11px] font-semibold text-sky-200/90">
            无需另装 VPN 客户端
          </span>
        </div>
      </div>
    </template>

    <!-- 中部 1：macOS / iOS / Android / 稳定性（2×2 卡片，放大高度与字号） -->
    <section class="grid flex-1 grid-cols-2 gap-3.5">
      <div
        v-for="feat in newFeatures"
        :key="feat.index"
        class="flex flex-col justify-center rounded-[20px] border border-white/95 bg-white/92 px-5 py-5 shadow-[0_12px_28px_-20px_rgba(15,23,42,0.28)]"
      >
        <div class="flex items-center justify-between gap-2">
          <span class="font-mono text-[13px] font-black text-[#1d4ed8]">NEW · {{ feat.index }}</span>
          <span class="rounded-full bg-[#eef3fb] px-3 py-1 text-[12px] font-bold text-[#334155]">
            {{ feat.badge }}
          </span>
        </div>
        <h3 class="mt-2.5 text-[21px] font-extrabold tracking-[-0.015em] text-[#0f172a]">
          {{ feat.title }}
        </h3>
        <p class="mt-2 text-[14.5px] font-medium leading-[1.6] text-[#475569]">
          {{ feat.desc }}
        </p>
      </div>
    </section>

    <!-- 中部 2：iPadOS / iPhone Duo / iOS 原生客户端实景预览（贴合宽高比不留白） -->
    <section
      class="flex flex-col rounded-[20px] border border-white/95 bg-white/92 px-4 py-3 shadow-[0_14px_32px_-20px_rgba(15,23,42,0.26)]"
    >
      <div class="mb-2 flex items-center justify-between">
        <div class="flex items-center gap-2">
          <span class="h-2 w-2 rounded-full bg-[#1d4ed8]" />
          <span class="text-[13.5px] font-extrabold text-[#0f172a]">iPadOS / iPhone Duo / iOS 原生 SwiftUI 实景预览</span>
        </div>
        <span class="text-[12px] font-semibold text-[#64748b]">全尺寸自适应布局 · 支持 SideStore 自签安装</span>
      </div>

      <div class="flex h-[354px] items-stretch gap-3">
        <div class="flex flex-[1.33] flex-col overflow-hidden rounded-[14px] border border-slate-900/[0.08] bg-[#f8fafc]">
          <img :src="ipadTimetableShot" alt="iPadOS 横屏课表" class="min-h-0 w-full flex-1 bg-white object-cover object-top" />
          <div class="flex shrink-0 items-center justify-between border-t border-slate-900/[0.06] bg-white px-3 py-1.5 text-[12px]">
            <span class="font-extrabold text-[#0f172a]">iPadOS 横屏 · 周课表</span>
            <span class="font-medium text-[#64748b]">宽屏课表与顶部悬浮导航</span>
          </div>
        </div>
        <div class="flex flex-[0.69] flex-col overflow-hidden rounded-[14px] border border-slate-900/[0.08] bg-[#f8fafc]">
          <img :src="iosDuoClosedShot" alt="iPhone Duo 折叠概览" class="min-h-0 w-full flex-1 bg-white object-cover object-top" />
          <div class="shrink-0 border-t border-slate-900/[0.06] bg-white px-2.5 py-1.5 text-center text-[11.5px] font-extrabold text-[#0f172a]">
            iPhone Duo 折叠
          </div>
        </div>
        <div class="flex flex-[0.46] flex-col overflow-hidden rounded-[14px] border border-slate-900/[0.08] bg-[#f8fafc]">
          <img :src="iosAcademicShot" alt="iOS 学业" class="min-h-0 w-full flex-1 bg-white object-cover object-top" />
          <div class="shrink-0 border-t border-slate-900/[0.06] bg-white px-2 py-1.5 text-center text-[11.5px] font-extrabold text-[#0f172a]">
            iOS · 学业
          </div>
        </div>
        <div class="flex flex-[0.46] flex-col overflow-hidden rounded-[14px] border border-slate-900/[0.08] bg-[#f8fafc]">
          <img :src="iosTimetableShot" alt="iOS 课表" class="min-h-0 w-full flex-1 bg-white object-cover object-top" />
          <div class="shrink-0 border-t border-slate-900/[0.06] bg-white px-2 py-1.5 text-center text-[11.5px] font-extrabold text-[#0f172a]">
            iOS · 课表
          </div>
        </div>
      </div>
    </section>
  </ScenicPosterShell>
</template>
