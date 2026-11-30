# 13 · 教务处门户（homepage）

> 门户（`/homepage/`）与教务在线（`/academic/`）是**两个子系统**：
> 门户是公开信息站，未登录可读；登录表单提交到 academic，两者共用同一套认证与验证码。
>
> 复测时间：**2026-11-30**（未登录、无 Cookie）。
> 探测工具：`node tools/probe/portal-probe.mjs`。
> 本文不含真实文章、附件名与个人信息，示例一律用占位符。

---

## 0. 结论速览

| 结论 | 说明 |
| --- | --- |
| 无需登录 | 首页、栏目、列表、详情、搜索都能匿名访问；门户本身没有个人化内容 |
| 统一认证 | 登录表单 `POST /academic/j_acegi_security_check`，字段 `j_username` / `j_password` / `j_captcha`，验证码 `/academic/getCaptcha.do` |
| 编码 UTF-8 | 与 academic 的 GBK 页面不同，**必须按响应头/`<meta>` 解码** |
| 无 RSS / JSON | 只有 HTML，需要解析 DOM |
| 导航是 JS | 栏目链接写成 `javascript:showColumn('text','339','#','_self')`，**没有真实 href**，栏目必须按 `columnId` 硬编码 |
| 内容规模 | 教务公告 3454 条 / 288 页；教学新闻 460 条 / 39 页；资料下载聚合 43 篇 / 11 个子栏目（2026-11-30） |
| 分页参数 | `pagingPage`（不是 `page` / `pageNo`），每页 `pagingNumberPer=12` |
| 附件 | `downloadTheolFile.do?id=<加密串>`，id 不能自拼，必须从详情页收割 |

---

## 1. 端点

| 端点 | 方法 | 作用 | 关键参数 | 实测 |
| --- | --- | --- | --- | --- |
| `/homepage/index.do` | GET | 门户首页 | — | 200，约 56 KB，UTF-8 |
| `/homepage/info.do` | GET | 栏目聚合页（含子栏目文章） | `columnId` | 200，公告页 17 篇（含子栏目） |
| `/homepage/infoArticleList.do` | GET | 栏目分页列表 | `columnId`、`pagingPage`、`pagingNumberPer`、`sortColumn`、`sortDirection` | 200，12 条/页 |
| `/homepage/infoSingleArticle.do` | GET | 文章详情 | `articleId` | 200，约 9 KB |
| `/homepage/downloadTheolFile.do` | GET | 附件下载 | `id`（加密串） | 200，PDF 实测约 880 KB |
| `/homepage/findArticleList.do` | POST | 站内搜索 | `pubStatus`、`domainColumnId`、`includeSubColumn`、`keyword` | 200，结果页为表格 |
| `/academic/j_acegi_security_check` | POST | 登录（跳 academic） | `j_username`、`j_password`、`j_captcha` | 与 academic 共用 |
| `/academic/getCaptcha.do` | GET | 登录验证码 | — | JPEG |

三种页面形态要分清：

- `info.do?columnId=X`：**栏目聚合**，会把子栏目的文章一起列出来（公告页 17 篇 vs 分页列表 12 篇）。
- `infoArticleList.do?columnId=X&pagingPage=N`：**纯列表**，带「共 N 条 / M 页」与翻页图标，适合做分页。
- `infoSingleArticle.do?articleId=Y`：**详情**，正文在 `#thirdcontent`。

---

## 2. 栏目清单

| columnId | 名称 | 类型 | 规模 | 备注 |
| ---: | --- | --- | --- | --- |
| 354 | 教务公告 | 列表 | 3454 条 / 288 页 | 首页中栏，最值得接 |
| 355 | 教学新闻 | 列表 | 460 条 / 39 页 | 首页中栏 |
| 353 | 热点新闻 | 单篇 | 1 篇 | 实际是「教务处介绍」 |
| 3981 | 教学成果 | 列表 | 2 篇 | 文章外链到 `news.hrbust.edu.cn` |
| 4055 | 创新创业 | 列表 | 11 篇 | 栏目页为列表 |
| 344 | 资料下载 | 聚合 | 43 篇 / 11 个子栏目 | 见 §2.1 |
| 339 | 组织机构 | 单篇/少量 | 1 篇 | 人员分工 |
| 340 | 工作职责 | 栏目 | — | 静态制度 |
| 341 | 工作流程 | 栏目 | — | 静态制度 |
| 342 | 专业设置 | 栏目 | — | 静态制度 |
| 343 | 管理文件 | 栏目 | — | 静态制度 |
| 346 | 教务信箱 | 说明页 | 1 篇 | **没有表单**，只有邮箱说明 |

常用资料与要点（首页左栏，均为单篇文章）：

| articleId | 内容 |
| ---: | --- |
| 416 | 校历及节假日安排 |
| 3354 | 新作息时间表 |
| 3451 / 3452 / 3453 | 教学工作要点（3 篇） |
| 380 | 教务处介绍 |
| 381 / 382 / 383 | 名师风采（3 篇） |

### 2.1 资料下载的子栏目

`info.do?columnId=344` 聚合以下子栏目（附件在文章详情里）：

| columnId | 内容类型 |
| ---: | --- |
| 442 | 教学大纲模板、教师登记表 |
| 445 | 竞赛榜单、期刊目录、实践课程流程 |
| 3508 | 多媒体教室分布与设备说明 |
| 3519 | 实验室表格与开课计划 |
| 443 | 出国留学、四六级缺考、期中检查模板 |
| 3271 | 网络教学平台帮助手册 |
| 444 | 学生证补办、缓考申请、成绩更改 |
| 2730 | 教学成果奖励办法 |
| 2334 | 毕业证明书 / 学位证明书说明 |
| 2106 | 调课演示动画 |
| 354 | 考风考纪通知（与公告共用） |

---

## 3. 数据结构

### 3.1 列表页

```html
<div class="page">
  <td class="classicLookSummary Summary">共<b>3,454</b>条，<b>1</b> / <b>288</b>页</td>
  ...
  <td><a href="?sortColumn=publicationDate&amp;pagingNumberPer=12&amp;columnId=354&amp;sortDirection=-1&amp;pagingPage=2&amp;">2</a></td>
  <img alt="上一页" src=".../previous(off).gif">
  <img alt="下一页" src=".../forward(on).gif">
</div>

<div class="articleList">
  <ul class="articleList">
    <li><div><a href="infoSingleArticle.do?articleId=5574&columnId=354" target="_blank">示例标题</a><span>2026-11-24</span></div></li>
  </ul>
</div>
```

| 字段 | 提取方式 |
| --- | --- |
| 标题 / 链接 | `li a[href]`，href 是相对地址，基准是 `/homepage/` |
| 日期 | 同一 `li` 内的 `YYYY-MM-DD` |
| 总数 / 总页数 | `共<b>N</b>条，<b>P</b> / <b>M</b>页` |
| 是否还有下一页 | `forward(on).gif`；第一页 `previous(off).gif` |
| 越界页 | 服务端会钳制到最后一页（`pagingPage` 超出也返回最后一页数据） |

> 列表行结构不完全统一（有的带外层 `div`，有的没有），解析时按 `<li>` 切块再取链接与日期最稳。

### 3.2 详情页

```html
<div id="thirdcontent">
  <li>发布日期：2026-11-24</li>
  <li>浏览次数：1260</li>
  <div style="...">正文段落（Word 粘贴的内联样式）</div>
  <p>附件：<a href="/homepage/downloadTheolFile.do?id=<加密串>">示例附件.pdf</a></p>
</div>
```

| 字段 | 说明 |
| --- | --- |
| 标题 | `<title>` 或详情页头部 |
| 发布日期 | `发布日期：YYYY-MM-DD` |
| 浏览次数 | `浏览次数：N`（站点计数，不是个人数据） |
| 正文 | `#thirdcontent` 内的 HTML，含大量 `style="..."` 与多余 `span`，需要清洗 |
| 附件 | `a[href*="downloadTheolFile"]`，`id` 是加密串，**只能原样回传** |
| 附件文件名 | 没有 `Content-Disposition`，只能取链接文本 |

### 3.3 搜索结果

结果页是**表格**，不是列表页的 `<li>`：

```html
<tr class="classicLook0">
  <td><a href="infoSingleArticle.do?articleId=368&columnId=" target="_blank">示例标题</a></td>
  <td>教学新闻</td>
  <td><div class="c">2010-06-13</div></td>
  <td><div class="c">9471</div></td>
</tr>
```

列顺序：标题 / 所属栏目 / 日期 / 浏览次数。搜索请求字段：

| 字段 | 取值 | 说明 |
| --- | --- | --- |
| `pubStatus` | 留空 | 传 `0` 会命中 0 条 |
| `domainColumnId` | 具体栏目，如 `354` | 留空会命中 0 条 |
| `includeSubColumn` | `1` | 包含子栏目 |
| `keyword` | 关键词 | — |

---

## 4. 功能拆分

按产品模块拆，接口只作数据源。

| 模块 | 子功能 | 数据源 | 未登录可读 | 现有客户端 | 建议 |
| --- | --- | --- | --- | --- | --- |
| 公告中心 | 公告列表 + 分页 + 详情 | `columnId=354` | 是 | **无**（现有「教学运行公告」是 academic 的另一接口） | P0，直接自研 |
| 公告中心 | 附件下载 | 详情页收割 `downloadTheolFile.do?id=` | 是 | 无 | 与详情一起做 |
| 新闻中心 | 教学新闻列表 + 详情 | `columnId=355` | 是 | 无 | P1 |
| 新闻中心 | 热点 / 教务处介绍 | `columnId=353`、`articleId=380` | 是 | 部分（介绍未接） | P2 |
| 资料下载 | 子栏目列表 + 附件 | `columnId=344` 及 §2.1 | 是 | web 用静态 `shared/resources.json`；android 只跳原站 | P1，改为动态 |
| 机构与制度 | 组织机构 / 职责 / 流程 / 专业设置 / 管理文件 | `339`–`343` | 是 | 无 | P2，静态内容可缓存 |
| 常用资料 | 校历、作息时间表、教学要点 | `416`、`3354`、`3451`–`3453` | 是 | 已有静态校历（来源 416） | 补作息表与要点 |
| 站内搜索 | 关键词搜索 | `POST findArticleList.do` | 是 | 无 | P1，注意两个必填参数 |
| 成果展示 | 教学成果 / 创新创业 | `3981`、`4055` | 是 | 无 | P3，多为外链 |
| 教务信箱 | 邮箱说明 | `columnId=346` | 是 | 无 | 不做（无表单，只有邮箱） |
| 登录入口 | 跳 academic 登录 | `/academic/j_acegi_security_check` | — | 三端已有登录 | 门户侧只需「去登录」链接 |
| 外链导航 | 教育部 / 省教育厅 / 理工主页 / 智慧树 / 维普等 | 首页右栏 | 是 | web 设置页有部分外链 | 做静态链接表即可 |

### 4.1 与现有功能的关系

- **不要**把门户公告与 academic 的「教学运行公告」混在一起：两者数据源、字段、分页都不同。
- 门户公告/新闻**不需要会话**，可以作为未登录首屏内容；academic 接口在没有会话时只能落登录页。
- 现有「资料查找」是静态清单（`shared/resources.json`），与门户 `344` 会重复；若要动态化，应改为抓 `344` 并保留静态兜底。

---

## 5. 坑

| 坑 | 说明 |
| --- | --- |
| `;jsessionid=` | 所有站内链接都可能带 URL 重写片段，抓取与展示前必须剥离 |
| 相对路径 | 列表 href 形如 `infoSingleArticle.do?...`，基准是 `/homepage/`，不是站点根 |
| 导航是 JS | `javascript:showColumn('text','339','#','_self')`，爬不到栏目树，只能硬编码 `columnId` |
| 分页参数名 | 是 `pagingPage`；`page` / `pageNo` 无效 |
| 无总页数文本 | 总数/页数在 `<b>` 标签里，按纯文本正则取不到 |
| 越界页 | `pagingPage` 超范围不会报错，会返回最后一页，容易误判「还有下一页」；以 `共 N 条` 计算更稳 |
| 正文脏 HTML | Word 粘贴，含内联样式、空 `span`、`&nbsp;`，需白名单清洗 |
| 附件 | `id` 是加密串；响应没有 `Content-Disposition`；HEAD 不可靠，需结合链接文本命名 |
| 搜索结果结构 | 表格行，不是 `<li>`，与列表页解析器不同 |
| 搜索必填 | `pubStatus` 必须留空、`domainColumnId` 必须给具体栏目，否则 0 命中 |
| 编码 | UTF-8；不要沿用 academic 的 GBK 解码 |
| 外链污染 | 部分文章指向 `news.hrbust.edu.cn`、旧 IP（`202.118.201.228` 等），需按域名过滤或重写 |
| 未登录 ≠ 无会话 | 门户可匿名读，但登录表单与 academic 共用会话；不要把匿名访问当成「已登录」 |

---

## 6. 复现

```bash
# 默认：首页 + 6 个栏目 + 首篇文章 + 落样本到 output/homepage
node tools/probe/portal-probe.mjs

# 只看教务公告两页，不落盘
node tools/probe/portal-probe.mjs --columns 354 --pages 2 --no-save

# 指定文章 + 站内搜索（搜索必须限定栏目）
node tools/probe/portal-probe.mjs --article <articleId> --search <关键词> --no-save

# 资料下载聚合页
node tools/probe/portal-probe.mjs --columns 344 --no-save
```

产物（`tools/probe/output/homepage/`）已被 `output/.gitignore` 忽略，**只存在于本地**。
