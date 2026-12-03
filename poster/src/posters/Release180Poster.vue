<script setup lang="ts">
// v1.7.0 → v1.8.0 版本更新海报（1200 × 1600，竖屏 3:4）
// 重点展示：1) 基于 mygo & mygo-md3e 的全新纯 Go 原生桌面端（特别鸣谢贡献者 @imicola）
//          2) 全端「即将考试」排序反转重要修复提醒（附 Android 考试页局部截取）
import androidQr from '../assets/android-qr.png'

const asset = (name: string) => `${import.meta.env.BASE_URL}${name}`
const iconUrl = asset('BetterHRBUST.png')
const awesomeMygoBadge = asset('awesome-mygo-badge.svg')
const imicolaAvatar = asset('imicola-avatar.png')
const desktopDashboardShot = asset('desktop-dashboard-light.png')
const desktopTimetableDarkShot = asset('desktop-timetable-dark.png')
const androidExamsShot = asset('android-exams-light.png')
const qrUrl = androidQr

const desktopFeatures = [
  {
    tag: 'PURE GO',
    title: '零 CGO 静态编译',
    desc: '告别 Tauri / WebView 依赖，单文件跨平台运行，启动更快更轻'
  },
  {
    tag: 'MD3E',
    title: '莫奈动态取色',
    desc: 'mygo-md3e 原生组件、Bento 概览与 HCT 语义色板，支持浅/深主题'
  },
  {
    tag: 'CORE',
    title: '桌面 / CLI / TUI 同源',
    desc: '抽离共享 Go 内核 core/，教务同步、课表计算与 AI 查询全端一致'
  },
  {
    tag: 'INSTALLER · ARM64',
    title: '全新安装与 ARM64 适配',
    desc: 'Windows 图形安装/卸载器与 Linux deb / rpm 包，全面适配 x86_64 / ARM64'
  }
]

const otherPlatforms = [
  {
    name: 'Android',
    badge: 'v1.8.0 · vc 10',
    desc: '修复考试排序、新增课程停课/恢复、液态玻璃开关与学业分段控件'
  },
  {
    name: 'Web & 油猴',
    badge: 'v1.8.0',
    desc: '修复考试排序、新增课程停课/恢复、液态玻璃主题切换器'
  },
  {
    name: 'CLI & TUI',
    badge: 'v1.8.0',
    desc: '统一共享 Go 内核 core/，同步修复即将考试排序并支持可选捆绑安装'
  }
]

const platforms = ['Windows', 'Linux', 'Android', 'Web', '油猴', 'TUI']
</script>

<template>
  <div class="poster-sheet relative h-[1600px] w-[1200px] overflow-hidden bg-[#f3f6fc] text-[#0f172a]">
    <!-- 顶部渐变彩条 -->
    <div class="absolute inset-x-0 top-0 z-20 h-[7px] bg-gradient-to-r from-[#2563eb] via-[#6366f1] to-[#f43f5e]" />

    <!-- 背景层：细腻光斑 + 细网格 -->
    <div class="pointer-events-none absolute inset-0">
      <div class="absolute inset-0 bg-[linear-gradient(160deg,#f8faff_0%,#eef2fb_55%,#e9eefb_100%)]" />
      <div class="absolute -left-[160px] -top-[200px] h-[660px] w-[660px] bg-[radial-gradient(closest-side,rgba(59,130,246,0.18),rgba(59,130,246,0))]" />
      <div class="absolute -right-[180px] top-[240px] h-[680px] w-[680px] bg-[radial-gradient(closest-side,rgba(99,102,241,0.16),rgba(99,102,241,0))]" />
      <div class="absolute -bottom-[220px] left-[80px] h-[640px] w-[640px] bg-[radial-gradient(closest-side,rgba(244,63,94,0.12),rgba(244,63,94,0))]" />
      <div
        class="absolute inset-0 opacity-50 [background-image:radial-gradient(rgba(15,23,42,0.08)_1px,transparent_1px)] [background-size:24px_24px]"
      />
    </div>

    <div class="relative flex h-full flex-col justify-between px-[48px] pb-[30px] pt-[34px]">
      <!-- 1. 顶部品牌栏 & 主标题区 -->
      <header>
        <div class="flex items-center justify-between">
          <div class="flex items-center gap-3.5">
            <img
              :src="iconUrl"
              alt="BetterHRBUST"
              class="h-[58px] w-[58px] rounded-[16px] object-contain drop-shadow-[0_10px_18px_rgba(37,99,235,0.22)]"
            />
            <div>
              <div class="text-[22px] font-black leading-none tracking-[-0.02em] text-[#0f172a]">BetterHRBUST</div>
              <div class="mt-1.5 text-[12.5px] font-semibold text-[#526077]">哈尔滨理工大学教务在线 · 全端第三方客户端</div>
            </div>
          </div>

          <div class="flex items-center gap-2.5">
            <span class="rounded-full bg-white/90 px-3.5 py-[7px] text-[13.5px] font-semibold text-[#7b88a1] ring-1 ring-inset ring-slate-900/[0.08]">
              v1.7.0
            </span>
            <svg class="size-[16px] text-[#94a3b8]" viewBox="0 0 20 20" fill="none">
              <path d="M4 10h11m0 0-4-4m4 4-4 4" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span
              class="rounded-full bg-gradient-to-r from-[#2563eb] to-[#6366f1] px-4 py-[7px] text-[14px] font-extrabold text-white shadow-[0_10px_22px_-10px_rgba(37,99,235,0.9)]"
            >
              v1.8.0
            </span>
          </div>
        </div>

        <!-- 主标题 + 标签行 -->
        <div class="mt-[18px] flex items-end justify-between gap-6">
          <div>
            <h1 class="text-[64px] font-black leading-[1.04] tracking-[-0.035em] text-[#0f172a]">
              纯 Go 原生
              <span class="bg-gradient-to-r from-[#2563eb] via-[#4f46e5] to-[#7c3aed] bg-clip-text text-transparent">
                桌面端重塑
              </span>
            </h1>
            <p class="mt-2 text-[17px] font-semibold text-[#475569]">
              告别 Tauri · 基于 <code class="rounded bg-blue-500/10 px-1.5 py-0.5 font-mono text-[15px] font-bold text-[#1d4ed8]">mygo</code> 与
              <code class="rounded bg-indigo-500/10 px-1.5 py-0.5 font-mono text-[15px] font-bold text-[#4338ca]">mygo-md3e</code> 从零构建，同步修复全端考试排序错误
            </p>
          </div>
          <div class="mb-1 flex shrink-0 flex-col items-end gap-1.5">
            <span class="rounded-full bg-[#0f172a] px-3.5 py-1.5 text-[11.5px] font-bold uppercase tracking-[0.16em] text-white">
              Release Notes · 2026.12
            </span>
            <span class="text-[12px] font-semibold text-[#64748b]">Android versionCode 10 · 全端统一发版</span>
          </div>
        </div>
      </header>

      <!-- 2. 核心主卡：纯 Go 原生桌面端 + imicola 致谢 + 双主题实机预览 -->
      <section
        class="relative mt-[18px] flex flex-col justify-between overflow-hidden rounded-[26px] border border-white/90 bg-white/85 p-[24px] shadow-[0_24px_50px_-24px_rgba(15,23,42,0.22)] backdrop-blur-md"
      >
        <!-- 卡片顶部：标题 + imicola 贡献者卡片 -->
        <div class="flex items-center justify-between gap-4">
          <div>
            <div class="flex items-center gap-2">
              <span class="rounded-md bg-[#2563eb] px-2.5 py-1 text-[11px] font-extrabold uppercase tracking-[0.12em] text-white">
                NEW DESKTOP
              </span>
              <span class="rounded-md bg-indigo-50 px-2.5 py-1 text-[11.5px] font-bold text-[#4338ca] ring-1 ring-inset ring-indigo-600/15">
                Windows · Linux（x86_64 / ARM64）
              </span>
              <a href="https://awesomemygo.dev/apps/betterhrbust" target="_blank" rel="noreferrer" class="inline-flex items-center">
                <img :src="awesomeMygoBadge" alt="Listed on Awesome MyGo" class="h-[24px] w-auto object-contain" />
              </a>
            </div>
            <h2 class="mt-2 text-[28px] font-black leading-tight tracking-[-0.02em] text-[#0f172a]">
              mygo × mygo-md3e 原生桌面工作台
            </h2>
          </div>

          <!-- imicola 头像与致谢 -->
          <div
            class="flex shrink-0 items-center gap-3 rounded-[18px] border border-indigo-200/70 bg-gradient-to-r from-[#f8faff] to-[#eef2ff] px-3.5 py-2.5 shadow-sm"
          >
            <img
              :src="imicolaAvatar"
              alt="imicola"
              class="h-[46px] w-[46px] rounded-full border-2 border-white object-cover shadow-md"
            />
            <div>
              <div class="flex items-center gap-1.5">
                <span class="text-[14.5px] font-extrabold text-[#0f172a]">@imicola</span>
                <span class="rounded-full bg-indigo-600/10 px-2 py-0.5 text-[10.5px] font-bold text-[#4338ca]">核心贡献</span>
              </div>
              <div class="mt-0.5 text-[11.5px] font-semibold text-[#526077]">
                mygo-md3e 作者与维护者
              </div>
            </div>
          </div>
        </div>

        <!-- 桌面端主截图展示区（主图 + 深色课表画中画） -->
        <div class="relative mt-[16px] h-[465px] w-full">
          <!-- 主窗口：概览浅色 -->
          <div
            class="h-full w-[88%] overflow-hidden rounded-[18px] border border-slate-900/10 bg-white shadow-[0_20px_42px_-18px_rgba(15,23,42,0.28)]"
          >
            <img
              :src="desktopDashboardShot"
              alt="桌面端概览"
              class="h-full w-full object-cover object-top"
            />
          </div>

          <!-- 叠层画中画：深色课表 -->
          <div
            class="absolute bottom-[10px] right-0 h-[258px] w-[410px] overflow-hidden rounded-[16px] border-[3px] border-white bg-[#0f172a] shadow-[0_24px_48px_-14px_rgba(15,23,42,0.55)]"
          >
            <div class="flex items-center justify-between bg-[#1e293b] px-3 py-1.5">
              <div class="flex items-center gap-1.5">
                <span class="size-2 rounded-full bg-rose-400" />
                <span class="size-2 rounded-full bg-amber-400" />
                <span class="size-2 rounded-full bg-emerald-400" />
              </div>
              <span class="text-[10.5px] font-bold tracking-wide text-slate-300">深色模式 · 课程表</span>
            </div>
            <img
              :src="desktopTimetableDarkShot"
              alt="桌面端深色课表"
              class="h-[calc(100%-26px)] w-full object-cover object-top"
            />
          </div>
        </div>

        <!-- 桌面端 4 宫格亮点 -->
        <div class="mt-[16px] grid grid-cols-4 gap-3">
          <div
            v-for="item in desktopFeatures"
            :key="item.title"
            class="rounded-[14px] border border-slate-200/80 bg-[#f8faff] px-3.5 py-3"
          >
            <div class="text-[10px] font-extrabold tracking-[0.14em] text-[#2563eb]">{{ item.tag }}</div>
            <div class="mt-1 text-[14.5px] font-extrabold text-[#0f172a]">{{ item.title }}</div>
            <div class="mt-1 text-[11.5px] font-medium leading-[1.45] text-[#526077]">{{ item.desc }}</div>
          </div>
        </div>
      </section>

      <!-- 3. 下半部分双栏 Bento：左（重要修复提醒 + Android 考试页截取） / 右（全端同步概览） -->
      <section class="mt-[16px] grid grid-cols-12 gap-[16px]">
        <!-- 左栏（7 列）：重要修复提醒 -->
        <div
          class="col-span-7 flex flex-col justify-between overflow-hidden rounded-[24px] border-2 border-rose-500/80 bg-gradient-to-br from-[#fff5f5] via-[#ffe8ec] to-[#ffdde3] p-[22px] shadow-[0_20px_42px_-18px_rgba(225,29,72,0.38)]"
        >
          <div class="flex items-center justify-between">
            <div class="flex items-center gap-2">
              <span class="rounded-md bg-[#e11d48] px-2.5 py-1 text-[11px] font-extrabold uppercase tracking-[0.12em] text-white shadow-sm">
                IMPORTANT FIX
              </span>
              <span class="text-[13px] font-extrabold text-[#be123c]">全端必看 · 强烈建议升级</span>
            </div>
            <span class="rounded-full bg-white/95 px-2.5 py-1 text-[11px] font-bold text-[#9f1239] ring-1 ring-inset ring-rose-500/25">
              Android / Web / 桌面 / TUI
            </span>
          </div>

          <div class="mt-[12px] grid grid-cols-12 items-center gap-4">
            <!-- 左侧文案 -->
            <div class="col-span-7 flex flex-col justify-between">
              <div class="flex items-baseline gap-2.5">
                <span class="text-[42px] font-black leading-none tracking-[-0.03em] text-[#e11d48]">注意！</span>
                <span class="rounded-md bg-rose-600/12 px-2 py-0.5 text-[12px] font-extrabold text-[#be123c]">高优先级修复</span>
              </div>
              <h3 class="mt-2 text-[22px] font-black leading-[1.2] tracking-[-0.02em] text-[#0f172a]">
                即将考试列表<span class="text-[#e11d48]">排序反转已修复</span>
              </h3>
              <p class="mt-2 text-[13.5px] font-semibold leading-[1.58] text-[#334155]">
                <span class="font-extrabold text-[#be123c]">此前所有历史版本全端</span>均存在「即将考试」倒序显示的错误——<span class="font-bold text-[#0f172a] underline decoration-rose-500 decoration-2 underline-offset-4">越临近开考的科目反而排在越后面</span>，容易看漏近期考试。
              </p>
              <div class="mt-2.5 rounded-[12px] border border-emerald-500/30 bg-white/95 px-3.5 py-2.5 shadow-sm">
                <div class="flex items-center gap-1.5 text-[12.5px] font-extrabold text-[#047857]">
                  <span class="inline-flex size-4 items-center justify-center rounded-full bg-emerald-500 text-[10px] text-white">✓</span>
                  v1.8.0 已恢复正确升序
                </div>
                <div class="mt-1 text-[11.5px] font-medium leading-[1.45] text-[#475569]">
                  按开考时间由近及远排列，临近考试的同学请尽快更新并核对日程。
                </div>
              </div>
            </div>

            <!-- 右侧：Android 考试页局部截取 -->
            <div class="col-span-5 flex flex-col items-center">
              <div
                class="h-[284px] w-full overflow-hidden rounded-[18px] border-2 border-white bg-white shadow-[0_16px_32px_-12px_rgba(15,23,42,0.3)]"
              >
                <img
                  :src="androidExamsShot"
                  alt="Android 考试日程正确排序示意"
                  class="h-full w-full scale-[1.03] object-cover object-[50%_36%]"
                />
              </div>
            </div>
          </div>
        </div>

        <!-- 右栏（5 列）：其余端更新 & 重点改进（深色卡片平衡视觉重心） -->
        <div
          class="col-span-5 flex flex-col justify-between rounded-[24px] bg-[#0f172a] p-[22px] text-white shadow-[0_20px_40px_-20px_rgba(15,23,42,0.5)]"
        >
          <div class="flex items-center justify-between">
            <div>
              <span class="text-[11px] font-extrabold uppercase tracking-[0.16em] text-indigo-300">ALL PLATFORMS</span>
              <h3 class="mt-0.5 text-[20px] font-black tracking-tight text-white">其余各端同步更新</h3>
            </div>
            <span class="rounded-full bg-white/10 px-2.5 py-1 text-[11px] font-bold text-slate-200">全端同步 v1.8.0</span>
          </div>

          <div class="mt-3 flex flex-1 flex-col justify-between gap-2.5">
            <div
              v-for="plat in otherPlatforms"
              :key="plat.name"
              class="flex flex-1 flex-col justify-center rounded-[14px] border border-white/10 bg-white/[0.06] px-4 py-3"
            >
              <div class="flex items-center justify-between">
                <span class="text-[15px] font-extrabold text-white">{{ plat.name }}</span>
                <span class="rounded bg-indigo-500/25 px-2.5 py-0.5 text-[11px] font-bold text-indigo-200">{{ plat.badge }}</span>
              </div>
              <p class="mt-1.5 text-[12px] font-medium leading-[1.5] text-slate-300">{{ plat.desc }}</p>
            </div>
          </div>
        </div>
      </section>

      <!-- 4. 底部信息栏 & 二维码 -->
      <footer
        class="mt-[14px] flex items-center justify-between rounded-[20px] border border-white/90 bg-white/80 px-[22px] py-[14px] shadow-[0_12px_28px_-18px_rgba(15,23,42,0.2)]"
      >
        <div class="flex flex-col gap-2">
          <div class="flex items-center gap-2">
            <span
              v-for="p in platforms"
              :key="p"
              class="rounded-full bg-slate-900/[0.06] px-3 py-1 text-[11.5px] font-bold text-[#334155]"
            >
              {{ p }}
            </span>
          </div>
          <div class="flex items-center gap-3 text-[12px] font-semibold text-[#64748b]">
            <span>GitHub · Glassous/BetterHRBUST</span>
            <span>·</span>
            <span>MIT 开源协议</span>
            <span>·</span>
            <span>全端免费无广</span>
          </div>
        </div>

        <div class="flex items-center gap-3.5">
          <div class="text-right">
            <div class="text-[13.5px] font-extrabold text-[#0f172a]">扫码下载 Android v1.8.0</div>
            <div class="mt-0.5 text-[11.5px] font-semibold text-[#64748b]">桌面端 / 油猴脚本请前往 Releases</div>
          </div>
          <img
            :src="qrUrl"
            alt="下载二维码"
            class="h-[66px] w-[66px] rounded-[12px] border border-slate-200 bg-white p-1 object-contain"
          />
        </div>
      </footer>
    </div>
  </div>
</template>
