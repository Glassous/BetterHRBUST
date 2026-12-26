<script setup lang="ts">
// v2.2.0 → v2.3.0 版本更新海报（1200 × 1600，竖屏 3:4）
// 纯排版设计（无贴图素材）：重点展示 aTrust 校外访问深度修复与全端选课功能上线，引入 landing 全端 OS Logo，二维码使用 v2.3.0 COS 直链
import ScenicPosterShell from '../components/ScenicPosterShell.vue'
import androidQr230 from '../assets/android-qr-2.3.0.png'

const asset = (name: string) => `${import.meta.env.BASE_URL}${name}`

const atrustFixes = [
  {
    step: '01',
    title: '原生登录与短信认证修复',
    desc: '修复 reAuthSubmit.do 参数（isMultifactor 传空串、isSleepAccount=1 省略 skipTmpReAuth），准确解析 reAuthUserId。'
  },
  {
    step: '02',
    title: '网关 401 与换票续签修复',
    desc: 'x-sdp-traceid 统一改用 16 位随机 hex；提升门户 Cookie 后清理 casJar，支持跟进 HTTP 200 JS /verify 跳转。'
  },
  {
    step: '03',
    title: '消除误判与 Cookie 竞态',
    desc: '教务跳转保留 Cookie，改由个人档案核验学号；修复 Android 竞态并补齐 iOS WKHTTPCookieStore 注入。'
  }
]

const electivePipeline = [
  {
    step: '01',
    name: '入口初始化',
    code: 'accessModule.do?moduleId=2050',
    desc: '先走必经模块入口，避免超时误报'
  },
  {
    step: '02',
    name: '状态与时间窗',
    code: 'electiveMgs → electiveStatus',
    desc: '严格按序拉取，区分开窗 / 闭窗 / 超时'
  },
  {
    step: '03',
    name: '余量与冲突检测',
    code: 'findCoursecapabilityAmount',
    desc: '批量查实时容量，校验时间冲突与课组规则'
  },
  {
    step: '04',
    name: '验证码与真结果',
    code: 'checkCaptcha + result.status',
    desc: '校验内层状态，防止外层 "0" 误判成功'
  }
]

const electiveFeatures = [
  {
    badge: '核心浏览',
    title: '待选 / 已选 / 课组',
    desc: '实时课容量与余量、时间冲突筛选、课组进度统计，支持全端统一展示。'
  },
  {
    badge: '批量操作',
    title: '暂存提交与退选',
    desc: '多门课程暂存后统一提交，内置图形验证码校验与退选二次确认。'
  },
  {
    badge: '只读检索',
    title: '全校开课目录',
    desc: 'Web / 桌面 / Android / TUI 额外内置全校开课检索，闭窗期仍可浏览。'
  },
  {
    badge: '精准状态',
    title: '闭窗降级与防误报',
    desc: '清晰区分开放选课、窗口关闭、超时并发上限与登录失效，不再笼统报错。'
  }
]

const osPlatforms = [
  {
    name: 'Android',
    sub: 'APK · API 30+',
    logo: asset('Android_logo.svg'),
    logoClass: 'h-[30px] w-auto',
    note: '选课 + aTrust',
    detail: 'gles-ui 1.0.7',
    accent: 'bg-emerald-50 border-emerald-200/70',
    tagClass: 'bg-emerald-600/10 text-emerald-700'
  },
  {
    name: 'iOS / iPadOS',
    sub: '未签名 IPA',
    logo: asset('Apple_logo.svg'),
    logoClass: 'h-[38px] w-auto',
    note: '选课 + WKCookie',
    detail: 'Build 17 · #72',
    accent: 'bg-sky-50 border-sky-200/70',
    tagClass: 'bg-sky-600/10 text-sky-700'
  },
  {
    name: 'macOS',
    sub: 'ARM64 原生',
    logo: asset('Apple_logo.svg'),
    logoClass: 'h-[38px] w-auto',
    note: '选课 + 多标签',
    detail: 'dmg · pkg · zip',
    accent: 'bg-slate-100 border-slate-300/70',
    tagClass: 'bg-slate-900/[0.08] text-slate-700'
  },
  {
    name: 'Windows',
    sub: 'x64 / ARM64',
    logo: asset('Windows_logo.svg'),
    logoClass: 'h-[36px] w-[36px]',
    note: '选课 + 多标签',
    detail: '安装版 / 便携版',
    accent: 'bg-blue-50 border-blue-200/70',
    tagClass: 'bg-blue-600/10 text-blue-700'
  },
  {
    name: 'Linux',
    sub: 'x64 / ARM64',
    logo: asset('Linux_logo.svg'),
    logoClass: 'h-[40px] w-auto',
    note: '选课 + 多标签',
    detail: 'deb / rpm 双格式',
    accent: 'bg-amber-50 border-amber-200/70',
    tagClass: 'bg-amber-600/10 text-amber-800'
  },
  {
    name: 'Web / 油猴',
    sub: 'Userscript',
    logo: asset('Tampermonkey_logo.svg'),
    logoClass: 'h-[36px] w-[36px]',
    note: '选课工作台',
    detail: 'dist 分支自动更新',
    accent: 'bg-zinc-100 border-zinc-300/70',
    tagClass: 'bg-zinc-800/[0.08] text-zinc-700'
  },
  {
    name: 'TUI / CLI',
    sub: '终端极客端',
    logo: asset('Terminal_logo.svg'),
    logoClass: 'h-[38px] w-[38px]',
    note: '热力图 + 子命令',
    detail: '快捷键 x 直达',
    accent: 'bg-indigo-50 border-indigo-200/70',
    tagClass: 'bg-indigo-600/10 text-indigo-700'
  }
]

const headerLogos = [
  { name: 'Android', src: asset('Android_logo.svg'), cls: 'h-4 w-auto' },
  { name: 'Apple', src: asset('Apple_logo.svg'), cls: 'h-4 w-auto brightness-0 invert' },
  { name: 'Windows', src: asset('Windows_logo.svg'), cls: 'h-3.5 w-3.5' },
  { name: 'Linux', src: asset('Linux_logo.svg'), cls: 'h-4 w-auto' },
  { name: 'Tampermonkey', src: asset('Tampermonkey_logo.svg'), cls: 'h-3.5 w-3.5 brightness-0 invert' },
  { name: 'Terminal', src: asset('Terminal_logo.svg'), cls: 'h-4 w-4' }
]

const footerPlatforms = ['Android', 'iOS', 'iPadOS', 'macOS', 'Windows', 'Linux', 'Web', 'TUI / CLI']
const cliSubcmds = ['status', 'list', 'show', 'selected', 'stats', 'catalog', 'check', 'add', 'drop']
const browserFeatures = ['多标签栏', '可编辑地址栏', '书签快捷栏', '页内查找', '缩放 / 打印', '开发者工具', '错误恢复条', '下载管理']
</script>

<template>
  <ScenicPosterShell
    from-version="v2.2.0"
    to-version="v2.3.0"
    badge-text="正式版"
    title="aTrust 修复 · 选课上线"
    subtitle="全端原生打通教务选课完整链路，深度修复三端 aTrust 登录认证与会话同步"
    :scenic-height="316"
    :qr-url="androidQr230"
    :platforms="footerPlatforms"
  >
    <!-- 顶部右侧：全端 Logo 紧凑徽章 -->
    <template #header-right>
      <div
        class="rounded-[18px] border border-white/25 bg-[#0c182b]/50 px-4 py-3 text-right text-white backdrop-blur-sm"
      >
        <div class="flex items-center justify-end gap-2">
          <img
            v-for="item in headerLogos"
            :key="item.name"
            :src="item.src"
            :alt="item.name"
            :class="item.cls"
          />
        </div>
        <div class="mt-2 flex items-center justify-end gap-2">
          <span class="font-mono text-[11px] font-bold uppercase tracking-[0.14em] text-sky-200/90">
            Release 2.3.0
          </span>
          <span class="h-1 w-1 rounded-full bg-white/45" />
          <span class="text-[12.5px] font-extrabold">七端同步发版</span>
        </div>
      </div>
    </template>

    <!-- 风景卡片底部：核心重点 1 —— aTrust 深度修复 -->
    <template #banner-bottom>
      <div class="border-t border-white/[0.16] pt-[16px]">
        <div class="flex items-center justify-between gap-4">
          <div class="flex items-center gap-2.5">
            <span class="rounded-full bg-[#38bdf8] px-3 py-1 text-[11.5px] font-black text-[#082f49]">
              核心修复
            </span>
            <h2 class="text-[25px] font-black tracking-[-0.02em] text-white">
              aTrust 校外访问与会话同步深度修复
            </h2>
          </div>

          <span class="rounded-full border border-white/20 bg-white/[0.10] px-3.5 py-1 text-[12px] font-bold text-white/90">
            Android · 桌面端 · iOS 三端对齐
          </span>
        </div>

        <div class="mt-3 grid grid-cols-3 gap-3">
          <div
            v-for="item in atrustFixes"
            :key="item.step"
            class="rounded-[16px] border border-white/[0.14] bg-white/[0.08] px-4 py-3"
          >
            <div class="flex items-center gap-2">
              <span
                class="inline-flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-white text-[11px] font-black text-[#0f2544]"
              >
                {{ item.step }}
              </span>
              <span class="text-[14.5px] font-extrabold text-white">{{ item.title }}</span>
            </div>
            <p class="mt-1.5 text-[12px] font-medium leading-[1.52] text-white/82">
              {{ item.desc }}
            </p>
          </div>
        </div>

        <div
          class="mt-3 flex items-center justify-between gap-4 rounded-[14px] border border-sky-300/30 bg-sky-400/[0.14] px-4 py-2"
        >
          <div class="flex items-center gap-2.5 text-[12.5px] font-semibold text-sky-100">
            <span class="shrink-0 rounded-full bg-[#38bdf8] px-2.5 py-0.5 text-[11px] font-black text-[#082f49]">
              同步加固
            </span>
            <span>
              统一 <strong class="font-extrabold text-white">JSESSIONID 配对复用</strong>、同步前核验与成绩 GET 请求；修复 #71 反复提示会话过期与 #72 iOS 编译问题
            </span>
          </div>
          <span class="shrink-0 font-mono text-[11px] font-semibold text-sky-200/90">
            Go + Android 回归测试通过
          </span>
        </div>
      </div>
    </template>

    <!-- 中部 1：核心重点 2 —— 全端选课中心上线 -->
    <section
      class="flex flex-col justify-between rounded-[24px] border border-white/95 bg-white/94 px-5 py-4.5 shadow-[0_16px_36px_-22px_rgba(15,23,42,0.28)]"
    >
      <div class="flex items-center justify-between gap-4">
        <div class="flex items-center gap-2.5">
          <span class="rounded-md bg-[#1d4ed8] px-2.5 py-1 text-[11px] font-black uppercase tracking-[0.12em] text-white">
            NEW · ELECTIVE
          </span>
          <h2 class="text-[26px] font-black tracking-[-0.02em] text-[#0f172a]">
            全端选课中心正式上线
          </h2>
        </div>
        <span class="rounded-full bg-[#eef3fb] px-3.5 py-1 text-[12px] font-bold text-[#1e3a8a]">
          开窗选课 · 闭窗降级 · 超时拆分
        </span>
      </div>

      <!-- 4 步实测选课链路 -->
      <div class="mt-3.5 grid grid-cols-4 gap-2.5">
        <div
          v-for="item in electivePipeline"
          :key="item.step"
          class="relative rounded-[14px] border border-blue-900/[0.08] bg-[#f4f7fd] px-3.5 py-2.5"
        >
          <div class="flex items-center gap-1.5">
            <span class="inline-flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-[#1d4ed8] font-mono text-[10.5px] font-black text-white">
              {{ item.step }}
            </span>
            <span class="text-[14px] font-extrabold text-[#0f172a]">{{ item.name }}</span>
          </div>
          <div class="mt-1.5 truncate font-mono text-[10.5px] font-bold text-[#1d4ed8]">
            {{ item.code }}
          </div>
          <div class="mt-1 text-[11.5px] font-medium leading-[1.4] text-[#475569]">
            {{ item.desc }}
          </div>
        </div>
      </div>

      <!-- 4 项核心能力卡片 -->
      <div class="mt-3 grid grid-cols-4 gap-2.5">
        <div
          v-for="feat in electiveFeatures"
          :key="feat.title"
          class="rounded-[16px] border border-slate-200/85 bg-white px-3.5 py-3 shadow-[0_8px_20px_-16px_rgba(15,23,42,0.28)]"
        >
          <span class="inline-block rounded-full bg-[#eef3fb] px-2.5 py-0.5 text-[10.5px] font-bold text-[#334155]">
            {{ feat.badge }}
          </span>
          <h3 class="mt-1.5 text-[15.5px] font-extrabold tracking-[-0.01em] text-[#0f172a]">
            {{ feat.title }}
          </h3>
          <p class="mt-1 text-[12px] font-medium leading-[1.5] text-[#475569]">
            {{ feat.desc }}
          </p>
        </div>
      </div>

      <!-- 深色极客条：TUI 与 CLI 选课亮点 -->
      <div class="mt-3 flex items-center justify-between gap-4 rounded-[16px] bg-[#0f172a] px-4 py-3 text-white">
        <div class="flex min-w-0 items-center gap-3">
          <img :src="asset('Terminal_logo.svg')" alt="Terminal" class="h-9 w-9 shrink-0" />
          <div class="min-w-0">
            <div class="flex items-center gap-2">
              <span class="text-[14px] font-extrabold text-white">TUI 选课工作台 & CLI 子命令</span>
              <span class="rounded bg-sky-400/20 px-2 py-0.5 font-mono text-[10.5px] font-bold text-sky-300">
                快捷键 x
              </span>
            </div>
            <p class="mt-0.5 text-[11.5px] font-medium text-slate-300">
              单字符状态列 · 6×7 冲突热力图 · 真彩色字符验证码（ctrl+g 放大 / ctrl+o 看图）
            </p>
          </div>
        </div>
        <div class="flex shrink-0 items-center gap-1 whitespace-nowrap">
          <code
            v-for="cmd in cliSubcmds"
            :key="cmd"
            class="rounded bg-white/[0.10] px-1.5 py-1 font-mono text-[10.5px] font-bold text-sky-200 ring-1 ring-inset ring-white/[0.08]"
          >
            {{ cmd }}
          </code>
        </div>
      </div>
    </section>

    <!-- 中部 2：全端 OS Logo 矩阵（全部来自 landing/public/） -->
    <section
      class="flex flex-col rounded-[24px] border border-white/95 bg-white/94 px-5 py-4 shadow-[0_14px_32px_-20px_rgba(15,23,42,0.26)]"
    >
      <div class="flex items-center justify-between">
        <div class="flex items-center gap-2.5">
          <span class="h-2.5 w-2.5 rounded-full bg-[#1d4ed8]" />
          <h3 class="text-[18px] font-black tracking-[-0.015em] text-[#0f172a]">
            全端 OS 同步支持 · 统一选课与校外直连体验
          </h3>
        </div>
        <span class="text-[12px] font-semibold text-[#64748b]">
          同一套教务核心逻辑 · 覆盖移动 / 桌面 / 网页 / 终端
        </span>
      </div>

      <div class="mt-3 grid grid-cols-7 gap-2.5">
        <div
          v-for="os in osPlatforms"
          :key="os.name"
          class="flex flex-col items-center justify-between rounded-[18px] border px-2 py-3.5 text-center"
          :class="os.accent"
        >
          <div class="flex h-[46px] items-center justify-center">
            <img :src="os.logo" :alt="os.name" :class="os.logoClass" />
          </div>
          <div class="mt-2">
            <div class="text-[13.5px] font-black leading-tight text-[#0f172a]">
              {{ os.name }}
            </div>
            <div class="mt-0.5 text-[10.5px] font-semibold text-[#64748b]">
              {{ os.sub }}
            </div>
          </div>
          <div class="mt-2.5 w-full space-y-1">
            <div
              class="rounded-full px-1.5 py-0.5 text-[10.5px] font-extrabold"
              :class="os.tagClass"
            >
              {{ os.note }}
            </div>
            <div class="font-mono text-[9.5px] font-semibold text-[#64748b]">
              {{ os.detail }}
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 中部 3：桌面端内置浏览器升级 + 生态与工程改进 -->
    <section class="grid flex-1 grid-cols-12 gap-3.5">
      <div
        class="col-span-7 flex flex-col justify-between rounded-[22px] border border-white/95 bg-white/94 px-5 py-4 shadow-[0_12px_28px_-20px_rgba(15,23,42,0.28)]"
      >
        <div>
          <div class="flex items-center justify-between">
            <span class="font-mono text-[11.5px] font-black text-[#1d4ed8]">DESKTOP · BROWSER</span>
            <span class="rounded-full bg-[#eef3fb] px-2.5 py-0.5 text-[11px] font-bold text-[#334155]">
              中文默认 · 安全收窄
            </span>
          </div>
          <h3 class="mt-1 text-[19px] font-extrabold tracking-[-0.015em] text-[#0f172a]">
            桌面端内置多标签浏览器升级
          </h3>
          <p class="mt-1.5 text-[12.5px] font-medium leading-[1.55] text-[#475569]">
            原生浏览器窗口补齐完整交互能力，并将 CAS 凭据自动填充严格收窄至对应登录页范围，降低误填风险。
          </p>
        </div>

        <div class="mt-3 grid grid-cols-4 gap-2">
          <span
            v-for="tag in browserFeatures"
            :key="tag"
            class="rounded-[10px] border border-blue-900/[0.08] bg-[#f4f7fd] px-2 py-1.5 text-center text-[11.5px] font-bold text-[#1e3a8a]"
          >
            {{ tag }}
          </span>
        </div>
      </div>

      <div
        class="col-span-5 flex flex-col justify-between rounded-[22px] border border-white/95 bg-white/94 px-5 py-4 shadow-[0_12px_28px_-20px_rgba(15,23,42,0.28)]"
      >
        <div>
          <div class="flex items-center justify-between">
            <span class="font-mono text-[11.5px] font-black text-[#4f46e5]">IMPROVEMENTS</span>
            <span class="rounded-full bg-indigo-50 px-2.5 py-0.5 text-[11px] font-bold text-indigo-700">
              v2.3.0
            </span>
          </div>
          <h3 class="mt-1 text-[19px] font-extrabold tracking-[-0.015em] text-[#0f172a]">
            生态与工程优化
          </h3>
          <ul class="mt-2 space-y-1.5 text-[12.5px] font-medium leading-[1.45] text-[#475569]">
            <li class="flex items-start gap-2">
              <span class="mt-[6px] h-1.5 w-1.5 shrink-0 rounded-full bg-[#4f46e5]" />
              <span>Android <code class="rounded bg-slate-100 px-1 py-0.5 font-mono text-[11px] font-bold text-[#0f172a]">gles-ui</code> 升级至 1.0.7 并适配菜单项参数</span>
            </li>
            <li class="flex items-start gap-2">
              <span class="mt-[6px] h-1.5 w-1.5 shrink-0 rounded-full bg-[#4f46e5]" />
              <span>COS 镜像流水线与管理端可观测性升级，新增持久化下载统计</span>
            </li>
            <li class="flex items-start gap-2">
              <span class="mt-[6px] h-1.5 w-1.5 shrink-0 rounded-full bg-[#4f46e5]" />
              <span>同步脱敏文档 <code class="rounded bg-slate-100 px-1 py-0.5 font-mono text-[11px] font-bold text-[#0f172a]">08-elective.md</code> 与全仓库版本号</span>
            </li>
          </ul>
        </div>

        <div class="mt-2.5 flex items-center justify-between border-t border-slate-900/[0.06] pt-2.5 text-[11.5px] font-semibold text-[#64748b]">
          <span>Contributors</span>
          <span class="font-mono font-bold text-[#0f172a]">@Glassous · @2258009564</span>
        </div>
      </div>
    </section>
  </ScenicPosterShell>
</template>
