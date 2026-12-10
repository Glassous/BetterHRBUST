<script setup lang="ts">
// v1.9.0 → v1.9.1 教务登录修复海报（1200 × 1600，竖屏 3:4）
// 重点展示：1) 教务课程接口权限变化导致「内部学生 ID / 学期」取不到，旧版登录直接失败
//          2) 附 Android 与桌面端旧版报错实录（截图由用户提供）
//          3) v1.9.1 取数链路：档案核对 → 课程页 → 学籍页 → 成绩页 逐级回退
import androidQr from '../assets/android-qr-1.9.1.png'

const asset = (name: string) => `${import.meta.env.BASE_URL}${name}`
const iconUrl = asset('BetterHRBUST.png')
const androidErrorShot = asset('academic-login-error-android.png')
const desktopErrorShot = asset('academic-login-error-desktop.png')
const qrUrl = androidQr

const fixPoints = [
  {
    index: '01',
    title: '内部学生 ID 多源回退',
    desc: '课程页取不到时改读学籍页 studentInfoModifyIndex.do 的明文 ID，仍为空才提示失败'
  },
  {
    index: '02',
    title: '学年学期补齐',
    desc: '课程页缺学年学期时改用成绩页默认学期；仍然缺失就保留旧课表，不写空数据'
  },
  {
    index: '03',
    title: '会话判定更准',
    desc: '只有登录页与 401 才算过期，接口权限提示、页面结构变化不再误判「会话已超时」'
  },
  {
    index: '04',
    title: '缓存写入保护',
    desc: '同步先核对个人档案学号；空课表、无法识别的成绩页一律保留本地缓存'
  }
]

const loginChain = [
  {
    step: '01',
    name: '个人档案',
    path: 'showPersonalInfo.do',
    desc: '先核对学号与身份，确认会话真的可用'
  },
  {
    step: '02',
    name: '课程页',
    path: 'currcourse.jsdo',
    desc: '首选来源，取内部学生 ID 与学年学期'
  },
  {
    step: '03',
    name: '学籍页',
    path: 'studentInfoModifyIndex.do',
    desc: '取不到 ID 时回退，解析明文内部学生 ID'
  },
  {
    step: '04',
    name: '成绩页',
    path: 'studentOwnScore.do',
    desc: '学期缺失时回退，读默认学年与学期'
  }
]

const platforms = ['Windows', 'Linux', 'Android', 'Web', '油猴', 'TUI']
</script>

<template>
  <div class="poster-sheet relative h-[1600px] w-[1200px] overflow-hidden bg-[#f3f6fc] text-[#0f172a]">
    <!-- 顶部渐变彩条 -->
    <div class="absolute inset-x-0 top-0 z-20 h-[7px] bg-gradient-to-r from-[#e11d48] via-[#8b5cf6] to-[#2563eb]" />

    <!-- 背景层：光斑 + 细网格 -->
    <div class="pointer-events-none absolute inset-0">
      <div class="absolute inset-0 bg-[linear-gradient(160deg,#f8faff_0%,#eef2fb_55%,#e9eefb_100%)]" />
      <div class="absolute -left-[160px] -top-[200px] h-[660px] w-[660px] bg-[radial-gradient(closest-side,rgba(244,63,94,0.16),rgba(244,63,94,0))]" />
      <div class="absolute -right-[180px] top-[260px] h-[680px] w-[680px] bg-[radial-gradient(closest-side,rgba(99,102,241,0.16),rgba(99,102,241,0))]" />
      <div class="absolute -bottom-[220px] left-[60px] h-[640px] w-[640px] bg-[radial-gradient(closest-side,rgba(59,130,246,0.14),rgba(59,130,246,0))]" />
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
              v1.9.0
            </span>
            <svg class="size-[16px] text-[#94a3b8]" viewBox="0 0 20 20" fill="none">
              <path d="M4 10h11m0 0-4-4m4 4-4 4" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span
              class="rounded-full bg-gradient-to-r from-[#e11d48] to-[#f43f5e] px-4 py-[7px] text-[14px] font-extrabold text-white shadow-[0_10px_22px_-10px_rgba(225,29,72,0.9)]"
            >
              v1.9.1 修复版
            </span>
          </div>
        </div>

        <!-- 主标题 + 标签行 -->
        <div class="mt-[20px] flex items-end justify-between gap-6">
          <div>
            <h1 class="text-[62px] font-black leading-[1.04] tracking-[-0.035em] text-[#0f172a]">
              教务登录
              <span class="bg-gradient-to-r from-[#e11d48] via-[#db2777] to-[#7c3aed] bg-clip-text text-transparent">
                已修复
              </span>
            </h1>
            <p class="mt-2.5 max-w-[800px] text-[15.5px] font-semibold leading-[1.55] text-[#475569]">
              教务调整课程接口权限后，内部学生 ID 与学年学期取不到，旧版登录与同步直接失败
            </p>
            <p class="mt-1 max-w-[800px] text-[15.5px] font-extrabold leading-[1.55] text-[#0f172a]">
              v1.9.1 已修复：
              <span class="text-[#e11d48]">档案核对 → 课程页 → 学籍页 → 成绩页</span>
              逐级回退，登录恢复正常
            </p>
          </div>
          <div class="mb-1 flex shrink-0 flex-col items-end gap-1.5">
            <span class="rounded-full bg-[#0f172a] px-3.5 py-1.5 text-[11.5px] font-bold uppercase tracking-[0.16em] text-white">
              Release Notes · 2026.12
            </span>
            <span class="text-[12px] font-semibold text-[#64748b]">Android versionCode 12 · 全端统一发版</span>
          </div>
        </div>
      </header>

      <!-- 2. 症状 → 修复 主卡 -->
      <section
        class="flex h-[580px] flex-col overflow-hidden rounded-[26px] border-2 border-rose-500/70 bg-gradient-to-br from-[#fff6f7] via-[#ffe9ee] to-[#ffe0e7] p-[24px] shadow-[0_24px_50px_-24px_rgba(225,29,72,0.35)]"
      >
        <div class="flex items-center justify-between">
          <div class="flex items-center gap-2">
            <span class="rounded-md bg-[#e11d48] px-2.5 py-1 text-[11px] font-extrabold uppercase tracking-[0.12em] text-white shadow-sm">
              IMPORTANT FIX
            </span>
            <span class="text-[13px] font-extrabold text-[#be123c]">全端必看 · 升级后恢复登录</span>
          </div>
          <span class="rounded-full bg-white/95 px-2.5 py-1 text-[11px] font-bold text-[#9f1239] ring-1 ring-inset ring-rose-500/25">
            旧版报错实录 · 截图来自用户反馈
          </span>
        </div>

        <div class="mt-[14px] grid flex-1 grid-cols-12 gap-[18px]">
          <!-- 左：症状与结论 -->
          <div class="col-span-6 flex flex-col">
            <h2 class="text-[33px] font-black leading-[1.16] tracking-[-0.02em] text-[#0f172a]">
              登录卡在
              <span class="text-[#e11d48]">「未获取到内部学生 ID」</span>
            </h2>
            <p class="mt-2.5 text-[13px] font-semibold leading-[1.65] text-[#46536b]">
              旧版把 <code class="rounded bg-rose-500/10 px-1 py-0.5 font-mono text-[12px] font-bold text-[#be123c]">currcourse.jsdo</code>
              当成唯一的身份来源，接口不再返回 ID 就直接判失败——Android 反复弹「重新登录」，桌面端点「登录并同步」也进不去课表。
            </p>

            <div class="mt-3 space-y-2">
              <div class="flex items-start gap-2 rounded-[10px] border border-rose-500/20 bg-white/85 px-3 py-2 text-[12px] font-semibold leading-[1.4] text-[#46536b]">
                <span class="mt-[1px] flex size-4 shrink-0 items-center justify-center rounded-full bg-[#e11d48] text-[8px] text-white">✕</span>
                <span><b class="font-extrabold text-[#0f172a]">Android</b> · 登录后反复弹「重新登录」，始终拿不到内部学生 ID</span>
              </div>
              <div class="flex items-start gap-2 rounded-[10px] border border-rose-500/20 bg-white/85 px-3 py-2 text-[12px] font-semibold leading-[1.4] text-[#46536b]">
                <span class="mt-[1px] flex size-4 shrink-0 items-center justify-center rounded-full bg-[#e11d48] text-[8px] text-white">✕</span>
                <span><b class="font-extrabold text-[#0f172a]">桌面端</b> · 提示「教务未返回学生标识」，只能离线浏览缓存</span>
              </div>
              <div class="flex items-start gap-2 rounded-[10px] border border-rose-500/20 bg-white/85 px-3 py-2 text-[12px] font-semibold leading-[1.4] text-[#46536b]">
                <span class="mt-[1px] flex size-4 shrink-0 items-center justify-center rounded-full bg-[#e11d48] text-[8px] text-white">✕</span>
                <span><b class="font-extrabold text-[#0f172a]">Web / 油猴 / TUI</b> · 共用同一套取数逻辑，登录同步同样中断</span>
              </div>
            </div>

            <div class="mt-3 rounded-[14px] border border-emerald-500/30 bg-white/95 px-4 py-3.5 shadow-sm">
              <div class="flex items-center gap-1.5 text-[13px] font-extrabold text-[#047857]">
                <span class="inline-flex size-4 items-center justify-center rounded-full bg-emerald-500 text-[10px] text-white">✓</span>
                v1.9.1 登录链路已恢复
              </div>
              <ul class="mt-2 space-y-1 text-[12px] font-medium leading-[1.5] text-[#475569]">
                <li>· 先核对个人档案，再取课表需要的内部学生 ID 与学期</li>
                <li>· 课程页取不到时回退学籍页，学期缺失时回退成绩页</li>
                <li>· 写入缓存前校验账号，空数据不再覆盖本地课表</li>
              </ul>
            </div>

            <div class="mt-auto flex flex-wrap items-center gap-1.5 pt-3">
              <span class="rounded-full bg-emerald-600 px-2.5 py-1 text-[10.5px] font-bold text-white">登录一次通过</span>
              <span class="rounded-full bg-emerald-600/12 px-2.5 py-1 text-[10.5px] font-bold text-[#047857]">课表照常同步</span>
              <span class="rounded-full bg-emerald-600/12 px-2.5 py-1 text-[10.5px] font-bold text-[#047857]">缓存不被覆盖</span>
              <span class="text-[10.5px] font-semibold text-[#5b7a72]">升级后无需重新绑定账号</span>
            </div>
          </div>

          <!-- 右：两张旧版报错截图 -->
          <div class="col-span-6 flex flex-col justify-center gap-3">
            <figure
              class="relative flex flex-col overflow-hidden rounded-[16px] border-2 border-white bg-white shadow-[0_16px_32px_-14px_rgba(15,23,42,0.32)]"
            >
              <figcaption class="flex items-center gap-1.5 bg-[#1f2937] px-3 py-[6px] text-[10.5px] font-extrabold text-white">
                <span class="flex size-3.5 items-center justify-center rounded-full bg-[#e11d48] text-[8px]">✕</span>
                Android · 旧版重新登录
                <span class="ml-auto text-[10px] font-semibold tracking-[0.08em] text-slate-400">报错实录</span>
              </figcaption>
              <img :src="androidErrorShot" alt="Android 旧版登录报错" class="w-full bg-white" />
            </figure>

            <figure
              class="relative flex flex-1 flex-col overflow-hidden rounded-[16px] border-2 border-white bg-white shadow-[0_16px_32px_-14px_rgba(15,23,42,0.32)]"
            >
              <figcaption class="flex items-center gap-1.5 bg-[#1f2937] px-3 py-[6px] text-[10.5px] font-extrabold text-white">
                <span class="flex size-3.5 items-center justify-center rounded-full bg-[#e11d48] text-[8px]">✕</span>
                桌面端 · 旧版登录同步
                <span class="ml-auto text-[10px] font-semibold tracking-[0.08em] text-slate-400">报错实录</span>
              </figcaption>
              <img :src="desktopErrorShot" alt="桌面端旧版登录报错" class="w-full bg-white" />
            </figure>
          </div>
        </div>
      </section>

      <!-- 3. 修复细节 4 宫格 -->
      <section>
        <div class="mb-[9px] flex items-baseline justify-between">
          <div class="flex items-baseline gap-2.5">
            <span class="text-[11px] font-extrabold uppercase tracking-[0.16em] text-[#2563eb]">FIX DETAILS</span>
            <h3 class="text-[19px] font-black tracking-tight text-[#0f172a]">四处加固，登录链路的每个薄弱点都补上</h3>
          </div>
          <span class="text-[11.5px] font-semibold text-[#64748b]">Android / Web / 桌面 / CLI / TUI 同步</span>
        </div>
        <div class="grid grid-cols-4 gap-3">
          <div
            v-for="item in fixPoints"
            :key="item.index"
            class="rounded-[18px] border border-slate-200/90 bg-white/90 px-[15px] py-[13px] shadow-[0_10px_24px_-18px_rgba(15,23,42,0.28)]"
          >
            <div class="flex items-center gap-2">
              <span class="font-mono text-[11px] font-black text-[#e11d48]">{{ item.index }}</span>
              <span class="h-px flex-1 bg-rose-500/25" />
            </div>
            <div class="mt-1.5 text-[14.5px] font-extrabold text-[#0f172a]">{{ item.title }}</div>
            <div class="mt-1 text-[11.5px] font-medium leading-[1.45] text-[#526077]">{{ item.desc }}</div>
          </div>
        </div>
      </section>

      <!-- 4. 新版取数链路（深色卡片平衡视觉） -->
      <section class="rounded-[24px] bg-[#0f172a] p-[24px] text-white shadow-[0_20px_40px_-20px_rgba(15,23,42,0.5)]">
        <div class="flex items-center justify-between">
          <div class="flex items-baseline gap-2.5">
            <span class="text-[11px] font-extrabold uppercase tracking-[0.16em] text-indigo-300">NEW FALLBACK CHAIN</span>
            <h3 class="text-[20px] font-black tracking-tight text-white">逐级回退取数，不再一次失败就报错</h3>
          </div>
          <span class="rounded-full bg-white/10 px-2.5 py-1 text-[11px] font-bold text-slate-200">四步里任一步拿到即通过</span>
        </div>

        <div class="mt-3.5 grid grid-cols-4 gap-2.5">
          <div
            v-for="item in loginChain"
            :key="item.step"
            class="relative rounded-[14px] border border-white/10 bg-white/[0.06] px-4 py-[14px]"
          >
            <div class="flex items-center gap-2">
              <span class="flex size-5 items-center justify-center rounded-full bg-indigo-500/25 font-mono text-[10.5px] font-black text-indigo-200">
                {{ item.step }}
              </span>
              <span class="text-[15px] font-extrabold text-white">{{ item.name }}</span>
            </div>
            <div class="mt-1.5 font-mono text-[10.5px] font-semibold text-indigo-300">{{ item.path }}</div>
            <p class="mt-1.5 text-[11.5px] font-medium leading-[1.5] text-slate-300">{{ item.desc }}</p>
          </div>
        </div>
      </section>

      <!-- 5. 底部信息栏 & 二维码 -->
      <footer
        class="flex items-center justify-between rounded-[20px] border border-white/90 bg-white/80 px-[22px] py-[14px] shadow-[0_12px_28px_-18px_rgba(15,23,42,0.2)]"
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
            <div class="text-[13.5px] font-extrabold text-[#0f172a]">扫码下载 Android v1.9.1</div>
            <div class="mt-0.5 text-[11.5px] font-semibold text-[#64748b]">桌面端 / 油猴脚本请前往 Releases</div>
          </div>
          <img
            :src="qrUrl"
            alt="Android v1.9.1 下载二维码"
            class="h-[84px] w-[84px] rounded-[12px] border border-slate-200 bg-white p-1.5 object-contain"
          />
        </div>
      </footer>
    </div>
  </div>
</template>
