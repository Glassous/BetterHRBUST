<script setup lang="ts">
// v2.3.0 → v2.4.0 版本更新海报（1200 × 1600，竖屏 3:4）
// 面向普通用户：零技术词汇、少副标题，聚焦桌面端性能提升、iOS 30+ 项优化与贴心新功能
import ScenicPosterShell from '../components/ScenicPosterShell.vue'
import androidQr240 from '../assets/android-qr-2.4.0.png'
import iosQr240 from '../assets/ios-qr-2.4.0.png'

const asset = (name: string) => `${import.meta.env.BASE_URL}${name}`

const desktopHighlights = [
  {
    step: '01',
    title: '安装包更轻更小',
    desc: '下载更快，安装和卸载一步到位，更省空间也更干脆。'
  },
  {
    step: '02',
    title: '翻页切换更顺滑',
    desc: '动画节奏更跟手，课表和列表多起来也依然流畅。'
  },
  {
    step: '03',
    title: '登录与同步更快',
    desc: '每一步进度都清楚可见，多个窗口同时开也不丢数据。'
  }
]

const iosOptimizations = [
  {
    tag: '界面',
    title: '外观全面焕新',
    desc: '补齐风景主题与首页卡片开关，深色模式和顶栏更协调。'
  },
  {
    tag: '课表',
    title: '全屏堆叠课视图',
    desc: '全新滑卡看课方式，一节一节翻看更沉浸、更顺眼。'
  },
  {
    tag: '流畅',
    title: '页面切换更轻快',
    desc: '聊天和翻课表互不拖慢，助手回复也能边写边看。'
  },
  {
    tag: '安心',
    title: '登录与日程更稳',
    desc: '账号数据分开保存，周次和考试日程更清晰，断网不丢课表。'
  }
]

const newSmallFeatures = [
  {
    badge: '课表',
    title: '直接查看考核方式',
    desc: '点开课程详情就知道怎么考核，顺便看到下一场考试和考场。',
    accent: 'bg-[#eef5ff] border-blue-200/70',
    badgeClass: 'bg-[#1d4ed8]/10 text-[#1d4ed8]'
  },
  {
    badge: '成绩',
    title: '目标分数试算',
    desc: '按各部分占比算算期末要考多少分，还能一起估算绩点。',
    accent: 'bg-[#eefaf5] border-emerald-200/70',
    badgeClass: 'bg-emerald-600/10 text-emerald-700'
  },
  {
    badge: '资料',
    title: '课程资料与附件搜索',
    desc: '想找真题或复习文档，直接搜课名或文件名就能找到。',
    accent: 'bg-[#f5f3ff] border-violet-200/70',
    badgeClass: 'bg-violet-600/10 text-violet-700'
  },
  {
    badge: '语言',
    title: '中英文一键切换',
    desc: '新增独立语言设置页，随时在中文和英文界面之间切换。',
    accent: 'bg-[#fff7ed] border-amber-200/70',
    badgeClass: 'bg-amber-600/10 text-amber-800'
  },
  {
    badge: '外观',
    title: '全新配色与风景主题',
    desc: '新增浅深色多套配色与极光、草甸风景，助手也能换头像和名字。',
    accent: 'bg-[#fdf2f8] border-pink-200/70',
    badgeClass: 'bg-pink-600/10 text-pink-700'
  },
  {
    badge: '考试',
    title: '冲突提醒与导入日历',
    desc: '时间撞了会提醒，没出考场有提示，还能一键加进手机日历。',
    accent: 'bg-[#f0f9ff] border-sky-200/70',
    badgeClass: 'bg-sky-600/10 text-sky-700'
  }
]

const androidTouches = [
  '弹窗和滑块手感更细腻',
  '首页菜单开合更灵动',
  '平板横屏双栏更好用',
  '底栏收起时助手边角探出',
  '上课提醒按学校时间准点响',
  '新增正圆表盘桌面小部件'
]

const headerLogos = [
  { name: 'Android', src: asset('Android_logo.svg'), cls: 'h-4 w-auto' },
  { name: 'Apple', src: asset('Apple_logo.svg'), cls: 'h-[20px] w-auto brightness-0 invert' },
  { name: 'Windows', src: asset('Windows_logo.svg'), cls: 'h-3.5 w-3.5' },
  { name: 'Linux', src: asset('Linux_logo.svg'), cls: 'h-4 w-auto' },
  { name: 'Tampermonkey', src: asset('Tampermonkey_logo.svg'), cls: 'h-3.5 w-3.5 brightness-0 invert' }
]

const footerPlatforms = ['Android', 'Wear OS', 'iOS', 'iPadOS', 'macOS', 'Windows', 'Linux', '网页版']
</script>

<template>
  <ScenicPosterShell
    from-version="v2.3.0"
    to-version="v2.4.0"
    badge-text="正式版"
    title="更快 · 更稳 · 更顺手"
    subtitle=""
    :scenic-height="280"
    :qr-url="androidQr240"
    :platforms="footerPlatforms"
  >
    <!-- 顶部右侧：平台图标紧凑徽章 -->
    <template #header-right>
      <div
        class="rounded-[18px] border border-white/25 bg-[#0c182b]/50 px-4 py-3 text-right text-white backdrop-blur-sm"
      >
        <div class="flex items-center justify-end gap-2.5">
          <img
            v-for="item in headerLogos"
            :key="item.name"
            :src="item.src"
            :alt="item.name"
            :class="item.cls"
          />
        </div>
        <div class="mt-2 flex items-center justify-end gap-2">
          <span class="text-[12.5px] font-extrabold text-sky-100">v2.4.0</span>
          <span class="h-1 w-1 rounded-full bg-white/45" />
          <span class="text-[12.5px] font-extrabold">全端同步更新</span>
        </div>
      </div>
    </template>

    <!-- 风景卡片底部：核心重点 1 —— 桌面端性能大幅增强 -->
    <template #banner-bottom>
      <div class="border-t border-white/[0.16] pt-[16px]">
        <div class="flex items-center justify-between gap-4">
          <div class="flex items-center gap-2.5">
            <span class="rounded-full bg-[#38bdf8] px-3 py-1 text-[12px] font-black text-[#082f49]">
              重点升级
            </span>
            <h2 class="text-[28px] font-black tracking-[-0.02em] text-white">
              桌面端性能大幅增强
            </h2>
          </div>

          <span class="rounded-full border border-white/20 bg-white/[0.10] px-3.5 py-1 text-[12px] font-bold text-white/90">
            Windows · macOS · Linux
          </span>
        </div>

        <div class="mt-3.5 grid grid-cols-3 gap-3.5">
          <div
            v-for="item in desktopHighlights"
            :key="item.step"
            class="rounded-[18px] border border-white/[0.16] bg-white/[0.09] px-4 py-3.5"
          >
            <div class="flex items-center gap-2">
              <span
                class="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-white text-[11.5px] font-black text-[#0f2544]"
              >
                {{ item.step }}
              </span>
              <span class="text-[16px] font-extrabold text-white">{{ item.title }}</span>
            </div>
            <p class="mt-2 text-[13px] font-medium leading-[1.55] text-white/85">
              {{ item.desc }}
            </p>
          </div>
        </div>

        <div
          class="mt-3 flex items-center justify-center rounded-[14px] border border-sky-300/30 bg-sky-400/[0.14] px-4 py-2 text-[13px] font-semibold text-sky-50"
        >
          桌面端同步新增<strong class="mx-1 font-black text-white">主题配色、风景外观与专属助手面板</strong>，常用功能一触即达
        </div>
      </div>
    </template>

    <!-- 中部 1：核心重点 2 —— iOS 端 30+ 项优化 -->
    <section
      class="flex flex-col justify-between rounded-[24px] border border-white/95 bg-white/94 px-6 py-4 shadow-[0_16px_36px_-22px_rgba(15,23,42,0.28)]"
    >
      <div class="flex items-center justify-between gap-4">
        <div class="flex items-center gap-4">
          <div class="flex items-baseline gap-1.5 rounded-[18px] bg-[linear-gradient(135deg,#0f172a_0%,#1d4ed8_100%)] px-4.5 py-2 text-white shadow-[0_10px_22px_-10px_rgba(29,78,216,0.65)]">
            <span class="text-[44px] font-black leading-none tracking-[-0.04em]">30+</span>
            <span class="text-[14px] font-extrabold text-sky-200">项优化</span>
          </div>
          <h2 class="text-[32px] font-black tracking-[-0.025em] text-[#0f172a]">
            iOS 端全方位打磨
          </h2>
        </div>
        <div class="flex items-center gap-2.5 rounded-full bg-[#eef3fb] px-4.5 py-2">
          <img :src="asset('Apple_logo.svg')" alt="Apple" class="h-[26px] w-auto opacity-85" />
          <span class="text-[17px] font-extrabold tracking-[-0.01em] text-[#334155]">iPhone · iPad</span>
        </div>
      </div>

      <div class="mt-4 grid grid-cols-4 gap-3">
        <div
          v-for="item in iosOptimizations"
          :key="item.title"
          class="rounded-[18px] border border-slate-200/90 bg-[#f8fafd] px-4 py-3.5"
        >
          <span class="inline-block rounded-full bg-[#e8f0fe] px-2.5 py-0.5 text-[11px] font-bold text-[#1d4ed8]">
            {{ item.tag }}
          </span>
          <h3 class="mt-2 text-[16.5px] font-extrabold tracking-[-0.01em] text-[#0f172a]">
            {{ item.title }}
          </h3>
          <p class="mt-1.5 text-[12.5px] font-medium leading-[1.55] text-[#475569]">
            {{ item.desc }}
          </p>
        </div>
      </div>

      <div
        class="mt-3.5 flex items-center justify-between gap-4 rounded-[14px] bg-[#0f172a] px-4 py-2.5 text-[12.5px] font-semibold text-slate-200"
      >
        <span>同时补齐分体底栏、英文界面、课程资料搜索、考核方式与考试导入日历</span>
        <span class="shrink-0 rounded-full bg-sky-400/20 px-3 py-0.5 text-[11.5px] font-bold text-sky-200">
          更顺手 · 更省心
        </span>
      </div>
    </section>

    <!-- 中部 2：新增几个贴心小功能 -->
    <section
      class="flex flex-1 flex-col justify-between rounded-[24px] border border-white/95 bg-white/94 px-6 py-4 shadow-[0_14px_32px_-20px_rgba(15,23,42,0.26)]"
    >
      <div class="flex items-center gap-2.5">
        <span class="h-3 w-3 rounded-full bg-[#1d4ed8]" />
        <h2 class="text-[24px] font-black tracking-[-0.02em] text-[#0f172a]">
          新增这些贴心小功能
        </h2>
      </div>

      <div class="mt-3.5 grid flex-1 grid-cols-3 gap-3">
        <div
          v-for="feat in newSmallFeatures"
          :key="feat.title"
          class="flex flex-col justify-center rounded-[18px] border px-4 py-3.5"
          :class="feat.accent"
        >
          <span
            class="inline-block w-fit rounded-full px-2.5 py-0.5 text-[11px] font-bold"
            :class="feat.badgeClass"
          >
            {{ feat.badge }}
          </span>
          <h3 class="mt-2 text-[17px] font-extrabold tracking-[-0.015em] text-[#0f172a]">
            {{ feat.title }}
          </h3>
          <p class="mt-1.5 text-[12.5px] font-medium leading-[1.52] text-[#475569]">
            {{ feat.desc }}
          </p>
        </div>
      </div>
    </section>

    <!-- 中部 3：Android 细节打磨 + 新增手表端支持 -->
    <section class="grid grid-cols-12 gap-3.5">
      <div
        class="col-span-7 flex flex-col justify-between rounded-[22px] border border-white/95 bg-white/94 px-5 py-4 shadow-[0_12px_28px_-20px_rgba(15,23,42,0.28)]"
      >
        <div class="flex items-center gap-2.5">
          <img :src="asset('Android_logo.svg')" alt="Android" class="h-4 w-auto" />
          <h3 class="text-[19px] font-black tracking-[-0.015em] text-[#0f172a]">
            Android 同样更好用
          </h3>
        </div>
        <div class="mt-3 grid grid-cols-2 gap-2">
          <div
            v-for="item in androidTouches"
            :key="item"
            class="flex items-center gap-2 rounded-[11px] bg-[#f4f7fd] px-3 py-2 text-[12.5px] font-bold text-[#1e3a8a]"
          >
            <span class="h-1.5 w-1.5 shrink-0 rounded-full bg-[#10b981]" />
            <span>{{ item }}</span>
          </div>
        </div>
      </div>

      <div
        class="col-span-5 flex flex-col justify-between rounded-[22px] border border-emerald-200/80 bg-[linear-gradient(145deg,#ecfdf5_0%,#f0f9ff_100%)] px-5 py-4 shadow-[0_12px_28px_-20px_rgba(15,23,42,0.22)]"
      >
        <div>
          <span class="inline-block rounded-full bg-emerald-600 px-2.5 py-0.5 text-[11px] font-black text-white">
            新成员
          </span>
          <h3 class="mt-2 text-[20px] font-black tracking-[-0.015em] text-[#0f172a]">
            新增手表端支持
          </h3>
          <p class="mt-2 text-[13px] font-medium leading-[1.6] text-[#334155]">
            支持 Wear OS 智能手表，抬腕就能看到下一节课和考试安排，还带来全新景深专属表盘。
          </p>
        </div>
        <div class="mt-3 flex items-center justify-between border-t border-emerald-900/[0.08] pt-2.5 text-[11.5px] font-bold text-[#047857]">
          <span>与手机端自动同步课表和考试安排</span>
        </div>
      </div>
    </section>

    <template #footer-links>
      <div class="mt-2 flex flex-col gap-1.5 text-[12.5px] font-medium text-[#475569]">
        <div class="flex flex-wrap items-center gap-x-4 gap-y-1">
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
        <div class="flex items-center gap-1.5">
          <span class="font-bold text-[#0f172a]">iOS 安装说明：</span>
          <code class="rounded bg-sky-600/[0.08] px-2 py-0.5 font-mono text-[12px] font-bold text-[#0369a1]">
            https://betterhrbust.kamisato.top/#/docs/ios
          </code>
        </div>
      </div>
    </template>

    <template #footer-qr>
      <div class="flex items-center gap-3.5">
        <div class="flex flex-col items-center gap-1">
          <img
            :src="androidQr240"
            alt="扫码下载 Android 版"
            class="h-[68px] w-[68px] rounded-[11px] border border-slate-900/[0.08] bg-white p-0.5"
          />
          <span class="text-[11px] font-extrabold leading-tight text-[#0f172a]">扫码下载 Android 版</span>
        </div>
        <div class="h-[60px] w-px bg-slate-900/[0.08]" />
        <div class="flex flex-col items-center gap-1">
          <img
            :src="iosQr240"
            alt="扫码下载 iOS 版"
            class="h-[68px] w-[68px] rounded-[11px] border border-slate-900/[0.08] bg-white p-0.5"
          />
          <span class="text-[11px] font-extrabold leading-tight text-[#0f172a]">扫码下载 iOS 版</span>
        </div>
      </div>
    </template>
  </ScenicPosterShell>
</template>
