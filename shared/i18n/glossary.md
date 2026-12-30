# BetterHRBUST 多语言术语表（Glossary）

本文档定义 `zh-CN`（简体中文）与 `en`（English）的上下文翻译规范，所有客户端、服务端、提示词与文档必须遵循，杜绝直译/机翻笑话。

## 1. 语言代码与回退规则

- 偏好取值（`languagePreference`）：
  - `system`：跟随系统（**默认值**；旧版本配置缺失该字段时等同 `system`）
  - `zh-CN`：简体中文
  - `en`：English
- 生效取值（`resolvedLocale`）：`zh-CN` | `en`
- 解析规则：
  1. 偏好为 `zh-CN` 或 `en` 时直接使用。
  2. 偏好为 `system` 或空/未知时，按系统语言列表（转小写、`_` 替换为 `-`）依次匹配：
     - `en*` → `en`
     - `zh*` → `zh-CN`
     - 其余未支持语言 → `zh-CN`

## 2. 国际格式约定（英文模式）

- 日期：无歧义 ISO `YYYY-MM-DD`（如 `2026-12-30`），短日期 `MM-DD`。
- 星期：`Mon` / `Tue` / `Wed` / `Thu` / `Fri` / `Sat` / `Sun`。
- 教学周：`Week 5`、`Week 1–16`、`Odd Weeks`、`Even Weeks`。
- 时间：24 小时制 `HH:mm`（如 `13:30–15:10`）。

## 3. 核心术语对照（禁止机翻）

| 简体中文 | English | 禁止使用 / 说明 |
| --- | --- | --- |
| 哈尔滨理工大学 | Harbin University of Science and Technology (HRBUST) | 学校官方英文名 |
| 教务在线 | Academic Portal | 不要译为 Educational Administration Online |
| 必修 | Required | 不要译为 Must Repair |
| 限选 | Restricted Elective | 不要译为 Limit Choose |
| 任选 | Free Elective | 不要译为 Free Choose |
| 挂科 / 不及格 | Failed Course / Failed | 不要译为 Hang Subject |
| 补考 | Makeup Exam | 不要译为 Supplement Exam |
| 重修 | Retake | 不要译为 Rebuild |
| 推免 / 推免资格 | Postgraduate Recommendation | 不要译为 Push-Free |
| 培养方案 | Academic Plan / Curriculum | 不要译为 Cultivation Scheme |
| 课组 | Course Group | 培养方案分组 |
| 学分 | Credits | 单数 Credit |
| 绩点 / GPA | GPA (5.0 Scale) | 哈理工五分制 |
| 学位绩点 | Degree GPA | 学位证算法专用 |
| 加权平均分 | Weighted Average | 不要直译 Weight Average |
| 优秀率 | Excellence Rate | 90+ 占比 |
| 留降级预警 | Academic Probation Warning | 不要直译 Drop Class Warning |
| 退学预警 | Dismissal Warning | 学业风险高档位 |
| 优秀 / 良好 / 中等 / 及格 / 不及格 | Excellent / Good / Fair / Pass / Fail | 五级制成绩展示映射 |
| 教学周 | Teaching Week | — |
| 大节 | Block (2 periods) | 哈理工常规 100 分钟大节 |
| 小节 | Period | 45 分钟单节 |
| 教学评价 | Course Evaluation | 不要译为 Teaching Appraise |
| 空教室 | Available Classrooms | 不要译为 Empty Classroom |
| 教学进程 | Academic Calendar & Phases | 学期阶段时间轴 |
| 学籍档案 | Enrollment Record | 不要译为 School Roll |
| 异动记录 | Status Changes | 不要译为 Abnormal Move |
| 校外 aTrust | Off-Campus aTrust VPN | 专有名词保留 aTrust |
| 上课提示 | Class Alert | 全设备可用提示功能 |
| 超级岛 | HyperIsland Live Alert | 小米澎湃 OS 3 形态 |
| 实况通知 | Live Notification | Android 16 形态 |
| 油猴脚本 | Userscript | 不要译为 Monkey Script |
| 莫奈取色 | Dynamic Color | Material You 取色 |
| 脱敏 / 打码 | Masked / Redacted | 不要译为 Desensitized |
| 跟随系统 | System Default | 语言/主题选项 |
| 离线缓存 | Offline Cache | 不要译为 Offline Store |
| 全量同步 | Full Sync | — |
| 手动刷新 | Manual Refresh | — |

## 4. 原始数据保护红线

以下字段来自哈尔滨理工大学教务在线及公开快照，**始终保持原文，不作翻译处理**：
- 课程名称、教师姓名、教学楼与教室编号、班级名称
- 公告标题与正文、下载资料标题与文件名
- 2025 专业目录原文、教学进程原始备注文本
- HTML 解析与业务匹配关键词（如 `"必修"`、`"限选"`、`"优秀"` 等），仅在 **UI 展示层** 映射为当前语言。

## 5. AI 助手回复语言策略

- **不在 AI 助手内部设置独立的语言开关**，直接跟随应用当前生效语言。
- 系统提示词中声明：默认回复语言为当前应用生效语言；**若用户使用其他语言提问，则用用户提问的语言回复**。
