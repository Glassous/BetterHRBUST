<script setup lang="ts">
// v1.9.1 → v2.0.0 功能更新海报（1200 × 1600，竖屏 3:4）
// 1) 顶部为加高版冬天白天风景岛卡片（圆角含左下/右下），内部底部嵌入「一键评教」核心功能卡片与开源致谢
// 2) 中部紧凑排列其余新功能与实景功能截图（一键评教、Android 门户公告/概览等，不放课表、不提新 UI）
// 3) 文案完全面向同学，不出现“模拟数据”等开发术语
import ScenicPosterShell from '../components/ScenicPosterShell.vue'

const asset = (name: string) => `${import.meta.env.BASE_URL}${name}`
const webEvaluationShot = asset('web-evaluation.png')
const androidDashboardShot = asset('android-dashboard-light.png')
const androidNoticesShot = asset('android-notices-light.png')

const evaluationSteps = [
  {
    step: '01',
    title: '一键读取并预填问卷',
    desc: '自动拉取待评课程与真实问卷，一键预填评分与评语，确认或微调后即可提交'
  },
  {
    step: '02',
    title: '逐门校验防误交',
    desc: '每门课独立重取隐藏字段，提交后自动回查学校列表核对状态，结构异常即停止'
  },
  {
    step: '03',
    title: '多端同步可用',
    desc: 'Web、油猴脚本、Android 与桌面端全量上线，同时保留手动配置问卷入口'
  }
]

const newFeatures = [
  {
    index: '01',
    badge: '桌面端 · Android',
    title: '校园服务与教务源站入口',
    desc: '集成校内官网、办事大厅、教师主页、图书馆等常用校内站点，支持在各教务源站间快捷切换并保持登录态。'
  },
  {
    index: '02',
    badge: '桌面端 · 会话隔离',
    title: '独立内置浏览器与 Cookie 隔离',
    desc: '内置浏览器升级为独立服务，校内各站点 Cookie 隔离存储、互不串扰，登录态过期时自动提示快捷重登。'
  },
  {
    index: '03',
    badge: 'Android · 桌面端',
    title: '九步实景交互导览',
    desc: '首次登录串起真实教务同步与九步功能指引，支持进度恢复；入口统一收拢至设置页，随时可重新查看。'
  },
  {
    index: '04',
    badge: 'Android · 实用补齐',
    title: '双日课表小组件、证件照与门户公告',
    desc: '桌面双日课表小组件置顶当前或下一节课；个人页支持展示学生证件照；教务通知接入门户公告并支持查看详情。'
  }
]
</script>

<template>
  <ScenicPosterShell
    from-version="v1.9.1"
    to-version="v2.0.0"
    badge-text="里程碑"
    title="一键评教 · 校园服务"
    subtitle="全端上线一键教学评价，新增校园服务入口、独立站点会话隔离与九步交互导览"
    :scenic-height="400"
  >
    <template #header-right>
      <div
        class="rounded-[16px] border border-white/25 bg-[#0c182b]/45 px-4 py-2.5 text-right text-white backdrop-blur-sm"
      >
        <div class="text-[11px] font-bold uppercase tracking-[0.14em] text-white/75">Release 2.0.0</div>
        <div class="mt-0.5 text-[14px] font-extrabold">核心新功能一览</div>
      </div>
    </template>

    <!-- 风景卡片内部底部：无缝嵌入「一键评教」核心新功能卡片 + 开源致谢 -->
    <template #banner-bottom>
      <div class="border-t border-white/[0.16] pt-[18px]">
        <div class="flex items-center justify-between gap-4">
          <div class="flex items-center gap-2.5">
            <span class="rounded-full bg-[#38bdf8] px-3 py-1 text-[11.5px] font-black text-[#082f49]">
              重点新功能
            </span>
            <h2 class="text-[26px] font-black tracking-[-0.02em] text-white">
              教学评价「一键评教」全端上线
            </h2>
          </div>

          <span class="rounded-full border border-white/20 bg-white/[0.10] px-3.5 py-1 text-[12px] font-bold text-white/90">
            Web · 油猴 · Android · 桌面端
          </span>
        </div>

        <div class="mt-3 grid grid-cols-3 gap-3">
          <div
            v-for="item in evaluationSteps"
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

        <!-- 开源致谢（置于风景卡片内部最底部） -->
        <div
          class="mt-3 flex items-center justify-between gap-4 rounded-[14px] border border-amber-300/30 bg-amber-400/[0.14] px-4 py-2"
        >
          <div class="flex items-center gap-2.5 text-[12.5px] font-semibold text-amber-100">
            <span class="shrink-0 rounded-full bg-amber-400 px-2.5 py-0.5 text-[11px] font-black text-[#451a03]">
              开源致谢
            </span>
            <span>
              感谢 <strong class="font-extrabold text-white">Leisurelybear</strong> 的
              <code class="rounded bg-white/15 px-1.5 py-0.5 font-mono text-[11.5px] font-bold text-amber-200"
                >Hrbust-Auto-Eva</code
              >（MIT）— 一键预填参考了该项目的问卷填写与评分组合。
            </span>
          </div>
          <span class="shrink-0 font-mono text-[11px] font-semibold text-amber-200/90">
            github.com/Leisurelybear/Hrbust-Auto-Eva
          </span>
        </div>
      </div>
    </template>

    <!-- 中部 1：其余核心新功能（2×2 紧凑卡片） -->
    <section class="grid grid-cols-2 gap-3">
      <div
        v-for="feat in newFeatures"
        :key="feat.index"
        class="rounded-[18px] border border-white/95 bg-white/92 px-4 py-3.5 shadow-[0_12px_28px_-20px_rgba(15,23,42,0.28)]"
      >
        <div class="flex items-center justify-between gap-2">
          <span class="font-mono text-[11.5px] font-black text-[#1d4ed8]">NEW · {{ feat.index }}</span>
          <span class="rounded-full bg-[#eef3fb] px-2.5 py-0.5 text-[11px] font-bold text-[#334155]">
            {{ feat.badge }}
          </span>
        </div>
        <h3 class="mt-1 text-[16.5px] font-extrabold tracking-[-0.01em] text-[#0f172a]">
          {{ feat.title }}
        </h3>
        <p class="mt-1 text-[12px] font-medium leading-[1.48] text-[#475569]">
          {{ feat.desc }}
        </p>
      </div>
    </section>

    <!-- 中部 2：新功能实景预览（Web 一键评教 + Android 门户公告 & 概览，填满画幅不留空位） -->
    <section
      class="flex flex-1 flex-col justify-between rounded-[20px] border border-white/95 bg-white/92 px-4 py-3.5 shadow-[0_14px_32px_-20px_rgba(15,23,42,0.26)]"
    >
      <div class="mb-2.5 flex items-center justify-between">
        <div class="flex items-center gap-2">
          <span class="h-2 w-2 rounded-full bg-[#1d4ed8]" />
          <span class="text-[13.5px] font-extrabold text-[#0f172a]">新功能实景截图</span>
        </div>
        <span class="text-[12px] font-semibold text-[#64748b]">Web 一键评教批量确认 · Android 门户公告与概览</span>
      </div>

      <div class="grid grid-cols-12 gap-3">
        <div class="col-span-8 flex flex-col overflow-hidden rounded-[14px] border border-slate-900/[0.08] bg-[#f8fafc]">
          <img :src="webEvaluationShot" alt="Web 一键评教" class="h-[404px] w-full object-cover object-top" />
          <div class="flex items-center justify-between border-t border-slate-900/[0.06] bg-white px-3.5 py-2 text-[12px]">
            <span class="font-extrabold text-[#0f172a]">Web · 一键评教批量确认</span>
            <span class="font-medium text-[#64748b]">自动读取真实问卷并预填选项与评语，逐门核对提交</span>
          </div>
        </div>
        <div class="col-span-2 flex flex-col overflow-hidden rounded-[14px] border border-slate-900/[0.08] bg-[#f8fafc]">
          <img :src="androidNoticesShot" alt="Android 门户公告" class="h-[404px] w-full object-cover object-top" />
          <div class="border-t border-slate-900/[0.06] bg-white px-2.5 py-2 text-center text-[11.5px] font-extrabold text-[#0f172a]">
            门户公告详情
          </div>
        </div>
        <div class="col-span-2 flex flex-col overflow-hidden rounded-[14px] border border-slate-900/[0.08] bg-[#f8fafc]">
          <img :src="androidDashboardShot" alt="Android 概览" class="h-[404px] w-full object-cover object-top" />
          <div class="border-t border-slate-900/[0.06] bg-white px-2.5 py-2 text-center text-[11.5px] font-extrabold text-[#0f172a]">
            课后自动顺延
          </div>
        </div>
      </div>
    </section>
  </ScenicPosterShell>
</template>
