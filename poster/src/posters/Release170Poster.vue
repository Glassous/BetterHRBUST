<script setup lang="ts">
// v1.6.0 → v1.7.0 版本更新海报（1200 × 1600，竖屏 3:4）
// 重点展示新增截图的两大特性：教务处门户（门户.png）与 Android 对话式 AI 助手（微信图片_20261202004314_76_21.jpg），
// 其余无截图更新以纯文字简述，并标注 Android 端“修复了大量的已知bug”。
import androidQr from '../assets/android-qr.png'

const asset = (name: string) => `${import.meta.env.BASE_URL}${name}`
const iconUrl = asset('BetterHRBUST.png')
const qrUrl = androidQr
const portalShot = asset('门户.png')
const aiShot = asset('微信图片_20261202004314_76_21.jpg')
const aiCopilotIcon = asset('ai-copilot.webp')

const portalHighlights = [
  { title: '免登录浏览', desc: '公告 / 新闻 / 资料 / 制度一站直达，支持站内搜索' },
  { title: '教务查询补齐', desc: '新增课程库检索、等级考试成绩、评教结果与专业表' },
  { title: '教务原站入口', desc: 'Web 与 Android 均可直接跳转或内置打开教务原站' }
]

const aiPoints = [
  { title: '流式对话', desc: '实时回复 · 多轮历史' },
  { title: '语音输入', desc: '支持语音输入' },
  { title: '识图调课', desc: '通知截图自动导入' }
]

const moreUpdates = [
  {
    index: '01',
    title: '全端 AI 识码与静默重登',
    desc: '全端支持 AI 自动识别并填充验证码；登录过期后可在后台静默重登，使用过程更连贯。'
  },
  {
    index: '02',
    title: 'Android 视觉重构与优化',
    desc: '全新首页布局与液态玻璃界面，交互更顺滑；新增课表日视图时间轴与跨周调课；修复了大量的已知bug。'
  },
  {
    index: '03',
    title: 'Web 与桌面端同步更新',
    desc: 'Web 端焕新界面风格，支持 AI 通知调课导入与语音输入；桌面端与终端同步升级。'
  }
]

const platforms = ['网页', '油猴', 'Windows', 'Linux', 'Android', 'TUI']
</script>

<template>
  <div class="poster-sheet relative h-[1600px] w-[1200px] overflow-hidden bg-[#eef3ff] text-[#0b1526]">
    <!-- 顶部彩色细条 -->
    <div class="absolute inset-x-0 top-0 h-[7px] bg-gradient-to-r from-[#1b64e0] via-[#4d63f5] to-[#8b5cf6]" />

    <!-- 背景：浅色渐变 + 三处光斑 + 网格 -->
    <div class="pointer-events-none absolute inset-0">
      <div class="absolute inset-0 bg-[linear-gradient(158deg,#f9fbff_0%,#eef3ff_46%,#e7eeff_100%)]" />
      <div class="absolute -left-[180px] -top-[250px] h-[780px] w-[780px] bg-[radial-gradient(closest-side,rgba(59,130,246,0.30),rgba(59,130,246,0))]" />
      <div class="absolute -right-[230px] top-[360px] h-[840px] w-[840px] bg-[radial-gradient(closest-side,rgba(139,92,246,0.24),rgba(139,92,246,0))]" />
      <div class="absolute -bottom-[280px] left-[40px] h-[700px] w-[700px] bg-[radial-gradient(closest-side,rgba(45,212,191,0.20),rgba(45,212,191,0))]" />
      <div
        class="absolute inset-0 opacity-60 [background-image:linear-gradient(to_right,rgba(15,23,42,0.05)_1px,transparent_1px),linear-gradient(to_bottom,rgba(15,23,42,0.05)_1px,transparent_1px)] [background-size:52px_52px] [mask-image:radial-gradient(72%_56%_at_50%_24%,#000_28%,transparent_100%)]"
      />
    </div>

    <div class="relative flex h-full flex-col px-[64px] pb-[34px] pt-[42px]">
      <!-- 品牌头 -->
      <div class="flex items-start justify-between">
        <div class="flex items-center gap-3.5">
          <img
            :src="iconUrl"
            alt="BetterHRBUST"
            class="h-[68px] w-[68px] object-contain drop-shadow-[0_12px_20px_rgba(27,100,224,0.28)]"
          />
          <div>
            <div class="text-[23px] font-extrabold leading-none tracking-[-0.02em]">BetterHRBUST</div>
            <div class="mt-2 text-[12.5px] font-medium text-[#5b6b84]">哈理工教务在线 · 第三方增强客户端</div>
          </div>
        </div>
        <div
          class="mt-1 flex items-center gap-2 rounded-full border border-white/80 bg-white/75 px-4 py-[9px] shadow-[0_10px_26px_-16px_rgba(15,23,42,0.55)]"
        >
          <span class="size-[7px] rounded-full bg-[#1b64e0]" />
          <span class="text-[12.5px] font-semibold text-[#33415c]">版本更新</span>
        </div>
      </div>

      <!-- 小标 + 版本跃迁 -->
      <div class="mt-[18px] flex items-center justify-between">
        <span
          class="rounded-full bg-[#1b64e0] px-3.5 py-[7px] text-[11px] font-bold uppercase tracking-[0.2em] text-white"
          >What's New</span
        >
        <div class="flex items-center gap-2.5">
          <span class="rounded-full bg-white/85 px-3.5 py-[7px] text-[14px] font-semibold text-[#8b98ae] ring-1 ring-inset ring-black/[0.07]"
            >v1.6.0</span
          >
          <svg class="size-[18px] text-[#a3b3c9]" viewBox="0 0 20 20" fill="none">
            <path
              d="M4 10h11m0 0-4-4m4 4-4 4"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
          <span
            class="rounded-full bg-gradient-to-r from-[#1b64e0] to-[#7b4bf6] px-4 py-[7px] text-[14px] font-bold text-white shadow-[0_14px_26px_-14px_rgba(79,70,229,0.95)]"
            >v1.7.0</span
          >
        </div>
      </div>

      <!-- 主标题 -->
      <h1 class="mt-[12px] text-[80px] font-black leading-[1.03] tracking-[-0.03em]">
        <span class="block">门户直达</span>
        <span class="relative mt-[2px] block">
          <span class="relative z-10 text-[#1b64e0]">AI 随行</span>
          <span
            class="absolute bottom-[-12px] left-[8px] z-0 h-[8px] w-[280px] rounded-full bg-[linear-gradient(90deg,#1b64e0,#7b4bf6)] opacity-85"
          />
        </span>
      </h1>

      <!-- 副标题 -->
      <p class="mt-[18px] text-[18px] font-medium leading-[1.58] text-[#42536e]">
        <span class="block">
          教务处门户免登录一站浏览，课程库、等级考试与<span class="font-bold text-[#0b1526]">教务原站入口</span>全线补齐。
        </span>
        <span class="mt-[2px] block">
          全端接入 <span class="font-bold text-[#0b1526]">AI 识码与静默重登</span>，Android 迎来对话式 AI 助手与液态玻璃新界面。
        </span>
      </p>

      <!-- 01 · 教务处门户与查询（新图：门户.png） -->
      <section class="mt-[18px]">
        <div class="flex items-baseline gap-3">
          <span class="text-[11.5px] font-extrabold tracking-[0.16em] text-[#1b64e0]">01</span>
          <span class="text-[22px] font-bold tracking-[-0.01em]">教务处门户 · 免登录直览</span>
          <span class="text-[12.5px] font-medium text-[#7a89a1]">Web / Android 同步上线 · 公告 · 资料 · 教务查询</span>
        </div>

        <div class="mt-[10px] flex items-stretch gap-5">
          <!-- 门户截图 -->
          <div
            class="relative h-[300px] w-[620px] shrink-0 overflow-hidden rounded-[18px] bg-[#12161f] shadow-[0_30px_60px_-34px_rgba(23,58,130,0.55),0_2px_10px_rgba(15,23,42,0.06)] ring-1 ring-white/80"
          >
            <img :src="portalShot" alt="教务处门户页面" class="block h-full w-full object-cover object-top" />
            <div class="pointer-events-none absolute inset-x-0 bottom-0 h-[44px] bg-[linear-gradient(to_top,rgba(18,22,31,0.85)_0%,rgba(18,22,31,0)_100%)]" />
            <div class="absolute left-3.5 top-3.5 flex items-center gap-1.5 rounded-full bg-[#0b1526]/85 px-3 py-1.5 text-[11px] font-semibold text-white ring-1 ring-white/15 backdrop-blur">
              <span class="size-[6px] rounded-full bg-[#4ade80]" />
              教务处门户 · 免登录浏览
            </div>
          </div>

          <!-- 右侧要点卡片 -->
          <div class="flex min-w-0 flex-1 flex-col justify-between rounded-[18px] border border-white/80 bg-white/75 p-5 shadow-[0_24px_48px_-30px_rgba(23,58,130,0.4)]">
            <div v-for="(item, idx) in portalHighlights" :key="item.title" :class="idx > 0 ? 'border-t border-black/[0.06] pt-3.5' : ''">
              <div class="flex items-center gap-2">
                <span class="size-[7px] rounded-full bg-[#1b64e0]" />
                <span class="text-[15.5px] font-bold text-[#0b1526]">{{ item.title }}</span>
              </div>
              <p class="mt-1 text-[13px] font-medium leading-[1.52] text-[#5b6b84]">{{ item.desc }}</p>
            </div>
          </div>
        </div>
      </section>

      <!-- 02 · Android 对话式 AI 助手（新图：微信图片_20261202004314_76_21.jpg） -->
      <section class="mt-[18px]">
        <div class="flex items-baseline gap-3">
          <span class="text-[11.5px] font-extrabold tracking-[0.16em] text-[#0ea5e9]">02</span>
          <span class="text-[22px] font-bold tracking-[-0.01em]">Android · 对话式 AI 教务助手</span>
          <span class="text-[12.5px] font-medium text-[#7a89a1]">实时流式回复 · 语音提问 · 通知截图调课</span>
        </div>

        <div
          class="relative mt-[10px] h-[326px] w-full overflow-hidden rounded-[22px] bg-[linear-gradient(118deg,#0a1020_0%,#111a30_58%,#1c1436_100%)] px-8 shadow-[0_30px_60px_-38px_rgba(11,16,26,0.9)]"
        >
          <div class="pointer-events-none absolute -left-[60px] -top-[120px] h-[320px] w-[320px] bg-[radial-gradient(closest-side,rgba(56,189,248,0.22),rgba(56,189,248,0))]" />
          <div class="pointer-events-none absolute -bottom-[140px] right-[120px] h-[360px] w-[360px] bg-[radial-gradient(closest-side,rgba(139,92,246,0.22),rgba(139,92,246,0))]" />

          <div class="relative flex h-full items-center justify-between gap-8">
            <div class="min-w-0 flex-1">
              <div class="flex items-center gap-3.5">
                <div class="flex size-[56px] shrink-0 items-center justify-center overflow-hidden rounded-[16px] bg-white/10 p-1 ring-1 ring-white/15 shadow-[0_10px_24px_-8px_rgba(56,189,248,0.45)]">
                  <img :src="aiCopilotIcon" alt="AI 助手" class="h-full w-full object-contain" />
                </div>
                <div>
                  <div class="inline-flex items-center gap-1.5 rounded-full bg-white/10 px-3 py-1 text-[11px] font-semibold text-[#7dd3fc] ring-1 ring-white/10">
                    <span class="size-[6px] rounded-full bg-[#38bdf8]" />
                    底栏独立入口 · 全新悬浮输入栏
                  </div>
                  <div class="mt-2 text-[24px] font-bold leading-[1.25] text-white">查课、算绩点、调课，一句话搞定</div>
                </div>
              </div>
              <div class="mt-3.5 text-[15px] font-medium leading-[1.6] text-white/75">
                支持实时流式回复与多轮对话历史；发送教务通知截图即可自动解析调课与补课并导入课表，同时支持语音输入。
              </div>
              <div class="mt-5 flex items-center gap-6">
                <template v-for="(item, i) in aiPoints" :key="item.title">
                  <div>
                    <div class="text-[12.5px] font-bold tracking-[0.08em] text-[#7dd3fc]">{{ item.title }}</div>
                    <div class="mt-0.5 text-[13.5px] font-medium text-white/70">{{ item.desc }}</div>
                  </div>
                  <span v-if="i < aiPoints.length - 1" class="h-[26px] w-px bg-white/15" />
                </template>
              </div>
            </div>

            <div class="shrink-0 rounded-[20px] bg-black/50 p-2 ring-1 ring-white/15 shadow-[0_20px_44px_-16px_rgba(0,0,0,0.95)]">
              <img
                :src="aiShot"
                alt="Android 对话式 AI 助手"
                class="block h-[282px] w-auto rounded-[14px]"
              />
            </div>
          </div>
        </div>
      </section>

      <!-- 更多更新与修复（纯文字） + 二维码 -->
      <section class="mt-auto">
        <div class="flex items-center gap-4">
          <span class="text-[10.5px] font-extrabold uppercase tracking-[0.26em] text-[#95a3b8]">More Updates &amp; Fixes</span>
          <span class="h-px flex-1 bg-black/[0.09]" />
        </div>
        <div class="mt-[12px] flex items-center justify-between gap-8">
          <div class="grid flex-1 grid-cols-3">
            <div
              v-for="(item, i) in moreUpdates"
              :key="item.index"
              :class="i === 0 ? 'pr-5' : 'border-l border-black/[0.07] px-5'"
            >
              <div class="flex items-baseline gap-2">
                <span class="text-[11px] font-extrabold tracking-[0.14em] text-[#1b64e0]">{{ item.index }}</span>
                <span class="text-[16px] font-bold tracking-[-0.01em]">{{ item.title }}</span>
              </div>
              <p class="mt-[6px] text-[12px] font-medium leading-[1.65] text-[#5b6b84]">{{ item.desc }}</p>
            </div>
          </div>

          <div class="flex shrink-0 flex-col items-center">
            <div class="relative size-[122px]">
              <img :src="qrUrl" alt="Android 端下载二维码" class="size-full rounded-[10px] object-contain" />
              <span
                class="absolute left-1/2 top-1/2 flex size-[26px] -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-[8px] bg-white"
              >
                <img :src="iconUrl" alt="BetterHRBUST" class="h-[15px] w-auto" />
              </span>
            </div>
            <div class="mt-[7px] whitespace-nowrap text-[12px] font-semibold text-[#42536e]">扫码下载 Android 端</div>
          </div>
        </div>
      </section>

      <!-- 页脚 -->
      <footer class="mt-[14px] flex items-center justify-between border-t border-black/[0.09] pt-[12px]">
        <div class="flex items-center gap-2.5 text-[12px] font-semibold text-[#5b6b84]">
          <template v-for="(platform, i) in platforms" :key="platform">
            <span>{{ platform }}</span>
            <span v-if="i < platforms.length - 1" class="size-[3px] rounded-full bg-[#c2cddd]" />
          </template>
        </div>
        <div class="flex items-center gap-2 text-[12px] font-medium text-[#7a89a1]">
          <span class="rounded-full bg-white/70 px-2.5 py-1 ring-1 ring-inset ring-black/[0.05]">Android 1.7.0 · versionCode 9</span>
          <svg class="size-[15px]" viewBox="0 0 16 16" fill="currentColor">
            <path
              d="M8 0C3.58 0 0 3.58 0 8a8 8 0 0 0 5.47 7.59c.4.07.55-.17.55-.38 0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49-2.69-.94-.09-.23-.48-.94-.82-1.13-.28-.15-.68-.52-.01-.53.63-.01 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66.07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.95 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82a7.4 7.4 0 0 1 2-.27c.68 0 1.36.09 2 .27 1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48 0 1.07-.01 1.93-.01 2.2 0 .21.15.46.55.38A8.01 8.01 0 0 0 16 8c0-4.42-3.58-8-8-8Z"
            />
          </svg>
          <span>github.com/Glassous/BetterHRBUST</span>
        </div>
      </footer>
    </div>
  </div>
</template>
