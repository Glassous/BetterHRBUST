# BetterHRBUST 竖屏宣传片技术规格 (`SPEC.md`)

## 画幅与帧率
- **Resolution**: `1080 × 1920` (9:16 Vertical)
- **FPS**: `30`
- **Duration**: `52.0 s` (`1560` frames exact)
- **Mix**: `44100 Hz`, Stereo 16-bit PCM (`2,293,200` samples per channel), Target Peak `-1.0 dBFS`
- **MP4**: H.264, AAC stereo `48000 Hz`

## 9:16 短视频平台安全区约束（抖音 / 小红书 / 视频号 / B站竖屏）
- **安全核心框**：`top >= 288px`, `bottom <= 1560px`（关键文案与核心 UI 优先集中在 `y: 288 ~ 1320px`）, `left >= 96px`, `right <= 984px`（`y > 840px` 右侧主文字与按钮尽量收在 `x <= 820px`，避让点赞/评论/转发悬浮栏）。
- **字体**：
  - 中文主字体：`NotoSansSC`（`@font-face` 引用 `assets/fonts/NotoSansSC-VF.ttf`，支持 400/500/700/900 连续字重）
  - 英文/数字字体：`Inter` / `JetBrains Mono`（HyperFrames 内置，等宽数字启用 `font-variant-numeric: tabular-nums`）
- **字号底线**：
  - 章节主标题：`64px – 82px`，字重 `900`，行高 `1.12`，每行 `<= 9` 汉字
  - 副标题 / 核心卖点：`32px – 38px`，字重 `500–700`
  - 徽章 / 标注：`>= 28px`，绝不使用 `< 26px` 的需要阅读正文

## 色彩 Token（与 BetterHRBUST MD3E 双主题同源）
- **极夜深底**：`#0B1224` / `#111B33`
- **晴白亮底**：`#F4F7FC` / `#FFFFFF`
- **品牌晴蓝（Primary）**：`#3B6FE8` / `#5B8DEF`
- **高光青蓝（Accent）**：`#38BDF8` / `#60A5FA`
- **活力翡翠（Success / AI）**：`#10B981`
- **暖琥珀（Exam / Alert）**：`#F59E0B`
- **深色正文**：`#0F172A` / 浅色正文：`#F8FAFC`

## 禁用项（防 AI 模板感）
- 禁止第 0 帧黑屏或纯 Logo 淡入（Frame 0 必须为完整有冲击力的画面）
- 禁止所有标题/卡片千篇一律的 `opacity 0 + translateY(30px)`
- 禁止在 `.clip` 节点上直接 tween `display` / `visibility` / `autoAlpha`
- 禁止无目的的持续上下浮动/呼吸缩放死循环
- 禁止使用 `Date.now()`、`Math.random()` 或 `requestAnimationFrame`
