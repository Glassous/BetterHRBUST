# 12 · 功能与接口能力矩阵

> 本文只回答三个问题：**这个功能能不能做、数据从哪个接口取、有什么坑**。
> 不含实现代码，也不含任何真实数据（学号、姓名、课程、成绩、内部 ID、加密参数一律用占位符）。
>
> 复测时间：**2026-11-30**（上次完整探测为 2026-10-08）。
> 探测方式：`tools/probe/` 全量探测 + 18 个菜单模块逐个跟随 + 空教室定向探测。
> 判定口径与 `catalog.mjs` 一致：`verified` = 实测 200 且拿到业务数据；`likely` = 路径存在但本次未取到数据；`gone` = 实测 404。

---

## 0. 本次复测规模

| 指标 | 数值 | 说明 |
| --- | ---: | --- |
| 请求总数 | 90 | 内置目录 56 + 递进发现 26 + 收敛轮 7 + 菜单跟随 |
| HTTP 200 | 79 | 含「提示信息」错误页 |
| 命中业务数据 | 52 | 关键字命中，且不是登录页/错误页 |
| 路径不存在（404） | 11 | **全部是 DWR 与少量旧路径**，见 §3 |
| 业务错误页（200 但报错） | 14 | 多为缺参数，见 §4 |
| 菜单模块 | 18 | `moduleId` 210 / 155 / 202 / 400 / 506 / 508 / 903 / 1070 / 2000 / 2010 / 2020 / 2021 / 2022 / 2030 / 2050 / 2060 / 2070 / 2090 |

> 所有落盘样本均已脱敏并位于 `tools/probe/output/`（gitignore 自忽略，**不入库**）。

---

## 1. 功能能力矩阵

「结论」一栏是本轮实测结果，不是设计建议。

| # | 功能 | 菜单入口 `moduleId` | 主接口 | 方法 | 结论 | 数据可得性 | 关键限制 |
| ---: | --- | --- | --- | --- | --- | --- | --- |
| 1 | 登录 | — | `j_acegi_security_check` | POST | 可用 | 会话 Cookie | 图形验证码为 JPEG；密码明文提交；会话失效返回登录页而非 401 |
| 2 | 菜单与模块调度 | — | `listLeft.do` → `accessModule.do` | GET | 可用 | 18 个模块 | 直连 `listLeft.do` 可能先返回空菜单壳（约 2.3 KB），先访问 `index_new.jsp` 后恢复（约 16 KB） |
| 3 | 我的信息 | — | `showPersonalInfo.do` | GET | 可用 | 14 个字段 + 学籍异动 | 含证件号、手机号、住址，前端展示需最小化 |
| 4 | 学籍信息（完整） | 2060 | `student/studentinfo/studentInfoModifyIndex.do` | GET | 可用 | 5 张信息表 | 与「我的信息」字段重叠；提交目标会改学籍，默认不探测 |
| 5 | 学生照片 | — | `manager/studentinfo/showStudentImage.jsp` | GET | 可用 | 二进制图片 | 需 `id=<随机数>&dataName=photo`；无法脱敏，样本只记元数据 |
| 6 | 教师照片 | — | `manager/studentinfo/infomanage/loadphoto.jsp` | GET | 不可用 | — | 页面链接带 `kind=teacher&userid=<明文>`，实测报 `For input string: ""` |
| 7 | 成绩（全部） | 2020 / 2021 | `manager/score/studentOwnScore.do` | POST/GET | 可用 | 全部历史成绩 | UTF-8；总评列名是「总评」不是「成绩」；GET 与 POST 等价 |
| 8 | 成绩（按学期） | 2020 | `manager/score/studentOwnScore.do` | POST | 可用 | 单学期成绩 | 需内部 `year`/`term`，不能传「2026」「秋」 |
| 9 | 学年学期列表 | — | `calendar/showCalendarYearTerm.do` | GET | 不可用 | 0 字节 | 需真实 `yearId`；**替代数据源见 §5.1** |
| 10 | 本学期课程与课表总览 | 2000 | `student/currcourse/currcourse.jsdo` | GET | 可用 | 课程表 + 课节分组 + 学期下拉 | 页面 `year`/`term` 的 value 是内部 ID；`studentid` 是教务内部 ID，不是学号 |
| 11 | 课表（合并 / 基础） | 2000 | `manager/coursearrange/showTimetable.do` | GET | 可用 | 两种视图 | `timetableType=STUDENT`；`sectionType=COMBINE` / `BASE` |
| 12 | 周次课表 | 2000 | `manager/coursearrange/studentWeeklyTimetable.do` | GET | 不可用 | 「提示信息 null」 | 仅带 `yearid` 不足，缺其他上下文；需继续找真实入口 |
| 13 | 个人教学计划 | 2070 | `manager/studyschedule/studentSelfSchedule.jsdo` | GET | 可用 | 4 个视图入口 | `studentId` 是**加密串**，必须从页面原样回传 |
| 14 | 培养方案（4 种视图） | 2070 | `studentScheduleShowByTerm.do` 等 4 个 | GET | 可用 | 学分结构 + 课程明细 | 约 450 KB / 320 KB / 96 KB / 10 KB；必须带加密 `studentId` |
| 15 | 近期考试安排 | 2030 | `student/exam/index.jsdo` | GET | 可用 | 当前无考试 | 只列 7 天内；当前学期无数据，无法验证解析细节 |
| 16 | 全部考试（分页） | 2030 | `manager/examstu/studentQueryAllExam.do` | GET | 可用 | 有历史数据 | URP 分页协议：`pagingPageVLID` / `pagingNumberPerVLID` / `sortColumnVLID` / `sortDirectionVLID` |
| 17 | 考试批次确认入口 | 2030 | `manager/examstu/examBatchContentConfirm.do` | GET | 等价跳转 | — | 302 到 `student/exam/index.jsdo?stuid=<内部ID>`，无独立数据 |
| 18 | 课程查询 | 202 | `manager/querycourse/index.jsdo` | GET | 可用 | 完整查询条件 | 表单字段多；`depid` / `roomsort` / `emanner` / `emode` 等为编码值，需从页面下拉取 |
| 19 | 课程详情 | 202 | `manager/querycourse/course_detail.jsdo` | GET | 可用 | 课程信息 | 必须带真实 `cid`（课程实例 ID），只能从本学期课程页收割 |
| 20 | 教师信息 | 202 | `manager/teacherinfo/showTeacherInfoItem.do` | GET | 可用 | 姓名/性别/院系/教研组 | 必须带明文 `userid`（教师 ID，与学生内部 ID 不同源） |
| 21 | 课程查询导出 Excel | 202 | `manager/querycourse/excel_exp.jsdo` | POST | 未验证 | 二进制 | 必须 POST + 完整查询条件；GET 直接 404，默认跳过 |
| 22 | 空教室（按周 / 整楼） | 1070 | `teacher/teachresource/roomschedule_week.jsdo` | POST | 可用 | 225 间教室 × 12 小节 | 每次只返回**一天**；整楼约 300 KB、约 5.2 s；`whichweek`=第几周、`week`=星期几，不能互换 |
| 23 | 空教室（按教室） | 1070 | `teacher/teachresource/roomschedule.jsdo` | POST | 不可用 | 全空表格 | 26 周 × 12 节全部无占用标记，**不能用于取空闲教室** |
| 24 | 教室级联下拉 | 1070 | `teacher/teachresource/roomschedulequery.jsdo` | POST | 可用 | 教学区/教学楼/教室 | 级联刷新是 **POST 自身**，不是 GET `?aid=`；`room` 需先选教学楼 |
| 25 | 学生选课 | 2050 | `manager/electcourse/elective.do` | GET | 当前关闭 | 「现在不能选课！」 | 功能存在，受选课窗口控制；入口 `jumppage.jsp` 自动提交 |
| 26 | 课节分组 | 2050 | `manager/electcourse/studentSelectCrgroupList.do` | GET | 无数据 | 需 `yearId`/`termId` | 返回 200 但无业务数据，参数语义与 `currcourse` 一致 |
| 27 | 重修重考报名 | 2010 | `student/remajor/signupsetting.jsdo` | GET | 只读 | 报名窗口 + 已报名课程 | 页面只有窗口列表（重修/重考/补考/免修/缓考/插班重修/已核对），当前无报名操作入口 |
| 28 | 等级考试报名 | 2090 | `student/skilltest/skilltest.jsdo` | GET | 无数据 | 两张表：可报名 / 我参加的考试 | 报名与取消由 JS 弹窗触发；当前没有开放报名的考试，操作 URL 未暴露 |
| 29 | 等级考试成绩 | 2022 | `student/queryscore/skilltestscore.jsdo` | GET | 可用 | 有数据 | 与「等级考试报名」是不同接口，容易混淆 |
| 30 | 课程通知 | 903 | `manager/notify/notify_list_student.jsdo` | GET | 可用 | 当前无通知 | 表头完整，功能可用 |
| 31 | 教学运行公告 | — （`checkPassword.do` 会 302 到这里） | `calendarinfo/viewCalendarInfo.do` | GET | 可用 | 公告列表 + 周切换 | **UTF-8**（不是 GBK）；`week` 参数可翻周 |
| 32 | 校历 | 400 | `calendar/calendarViewList.do` | GET | 可用 | 校历表 + 导出 Word 按钮 | 用于把「第 N 周」换算成真实日期 |
| 33 | 校历详情（按日期） | 400 | `calendar/findSchoolCalendarDetailByDate.do` | GET | 不可用 | 需 `dateVal` | 必须带日期参数，空值返回错误页 |
| 34 | 教学评价列表 | 506 / 508 | `eva/index/resultlist.jsdo` | GET | 可用 | 已评估课程列表 | 「评估课程」与「教学评价」落到同一页面 |
| 35 | 教学评价结果 | 506 / 508 | `eva/stat/resultstat_user.jsdo` | GET | 可用 | 平均分/等级/标准差 | 需从列表页收割 `verificationCode` + `cid` + `year` + `term` + `usid`，**不能自拼** |
| 36 | 教学评价提交 | 506 / 508 | 问卷页的 `form.action`（动态） | POST | 已实现 | 动态表单 | 先 GET 问卷页取隐藏字段与 action，再 POST；web/android 已实现「提交后回读列表核对」。当前账号课程全部「已评估」，本轮无法复测 |
| 37 | 修改密码 | 155 | `sysmgr/user_password.jsdo` | GET/POST | 可用 | 表单 | 提交会真实改密；`ff` 是提交按钮字段，值为 `修 改` |
| 38 | 学籍异动记录 | — | 随「我的信息」「学籍信息」返回 | GET | 可用 | 异动类型/时间/原因/备注 | 无独立接口 |
| 39 | 专业/班级级联 | 2060 | `student/studentinfo/changeClass.do` 等 | GET | 部分可用 | 小片段 HTML | `changeClass`/`changeMajor`/`changeDirection`/`changeArea` 可用；`changeOnylClass`/`changeLeanStyle` 实测 404 |
| 40 | 修改密码 / 账户类其它 | 155 | `sysmgr/modifypasswd_user.jsdo` | POST | 存在 | — | 会改数据，默认不探测 |
| 41 | 教师课表 | — | `showTimetable.do?timetableType=TEACHER` | GET | 不可用（无权限） | 错误页 | 学生账号无法查教师课表 |
| 42 | DWR 接口 | — | `dwr/*` | — | 不可用（已移除） | 全部 404 | 2026-11-30 复测：DWR 整站下线，不要再投入 |

**图例**：可用 ｜ 条件可用/参数缺失 ｜ 当前关闭 ｜ 不可用 ｜ 未探明

---

## 2. 接口状态明细

只列本轮有变化或需要特别注意的接口。完整定义以 [`tools/probe/catalog.mjs`](../../tools/probe/catalog.mjs) 为准。

| key | 路径 | 方法 | 状态 | 有数据 | 备注 |
| --- | --- | --- | ---: | --- | --- |
| `auth.root` | ``（基址） | GET | 302 | — | 302 到登录页，是会话失效基准 |
| `auth.captcha` | `getCaptcha.do` | GET | 200 | 二进制 | 实际为 JPEG |
| `auth.listLeft` | `listLeft.do` | GET | 200 | 是 | 首次可能返回空菜单壳，重试/先访问门户页后正常 |
| `dispatch.accessModule` | `accessModule.do` | GET | 302 | — | 18 个 `moduleId` 全部可用，是功能发现主入口 |
| `dispatch.checkPassword` | `checkPassword.do` | GET | 302 | — | 302 到 `calendarinfo/viewCalendarInfo.do`（不再是改密提醒） |
| `student.myInfo` | `showPersonalInfo.do` | GET | 200 | 是 | 与学籍信息字段重叠 |
| `student.context` | `student/currcourse/currcourse.jsdo` | GET | 200 | 是 | 课程 + 课节 + 学期下拉 |
| `student.remajor` | `student/remajor/signupsetting.jsdo` | GET | 200 | 是（只读） | 报名窗口 + 已报名课程 |
| `student.skilltest` | `student/skilltest/skilltest.jsdo` | GET | 200 | 否 | 当前无开放考试 |
| `student.skilltestScore` | `student/queryscore/skilltestscore.jsdo` | GET | 200 | 是 | 等级考试成绩 |
| `score.all` | `manager/score/studentOwnScore.do` | POST | 200 | 是 | UTF-8；约 56 KB |
| `score.byTerm` | 同上 | POST | 200 | 是 | 需内部 `year`/`term` |
| `score.yearTermList` | `calendar/showCalendarYearTerm.do` | GET | 200 | 否（0 B） | 需 `yearId`，本轮不可用 |
| `timetable.student` / `studentBase` | `manager/coursearrange/showTimetable.do` | GET | 200 | 是 | 两种 `sectionType` |
| `timetable.weekly` | `manager/coursearrange/studentWeeklyTimetable.do` | GET | 200 | 否 | 「提示信息 null」，参数不足 |
| `timetable.selfSchedule` | `manager/studyschedule/studentSelfSchedule.jsdo` | GET | 200 | 是 | 4 个跳转入口 |
| `plan.showByTerm` 等 4 个 | `manager/studyschedule/studentSchedule*.do` | GET | 200 | 是 | 需加密 `studentId` |
| `exam.arrange` | `student/exam/index.jsdo` | GET | 200 | 否（当前） | 只列近期 7 天 |
| `exam.allList` | `manager/examstu/studentQueryAllExam.do` | GET | 200 | 是 | 分页参数见 §1 #16 |
| **`exam.batchConfirm`（新）** | `manager/examstu/examBatchContentConfirm.do` | GET | 302 | — | 等价于 `exam.arrange` 入口 |
| `course.query` | `manager/querycourse/index.jsdo` | GET | 200 | 是 | 查询条件齐全 |
| `course.detail` | `manager/querycourse/course_detail.jsdo` | GET | 200 | 是 | 需 `cid` |
| `course.teacherInfo` | `manager/teacherinfo/showTeacherInfoItem.do` | GET | 200 | 是 | 需教师 `userid` |
| `classroom.roomscheduleWeek` | `teacher/teachresource/roomschedule_week.jsdo` | POST | 200 | 是 | 唯一可用的空闲教室数据源 |
| `classroom.roomschedule` | `teacher/teachresource/roomschedule.jsdo` | POST | 200 | 否 | 无占用标记 |
| `elective.main` | `manager/electcourse/elective.do` | GET | 200 | 否 | 「现在不能选课！」 |
| `notice.courseNotice` | `manager/notify/notify_list_student.jsdo` | GET | 200 | 否 | 当前无通知 |
| `notice.calendar` | `calendar/calendarViewList.do` | GET | 200 | 是 | UTF-8；约 20 KB |
| `notice.calendarInfo` | `calendarinfo/viewCalendarInfo.do` | GET | 200 | 是 | UTF-8；公告 + 周切换 |
| `notice.markRead` | `calendarinfo/updateUserMessageBrowseStatus.do` | POST | 200 | 否 | 只接受 POST；会改已读状态 |
| `eva.result` | `eva/index/resultlist.jsdo` | GET | 200 | 是 | 评价列表 |
| **`eva.stat`（新）** | `eva/stat/resultstat_user.jsdo` | GET | 200 | 是 | 需 `verificationCode` 等 5 个参数 |
| `sysmgr.password` | `sysmgr/user_password.jsdo` | GET | 200 | 是 | 表单页 |
| `dwr.*` | `dwr/index.html` 等 6 个 | GET | **404** | — | 整站下线 |

---

## 3. 本轮变化（相对 2026-10-08）

| 变化 | 证据 | 影响 |
| --- | --- | --- |
| **DWR 整站下线** | `dwr/index.html`、`dwr/test/*`、`dwr/interface/*`、`dwr/engine.js` 全部 404（此前均 200） | 删掉 DWR 相关代码与文档条目，不要再探索 |
| **新增「教学评价结果」接口** | 评价列表页操作列指向 `eva/stat/resultstat_user.jsdo?...`，实测 200 且返回平均分/等级/标准差 | 可做「评教结果查看」，参数必须从列表页收割 |
| **新增考试批次入口** | 菜单 `moduleId=2030` → `examBatchContentConfirm.do` → 302 `student/exam/index.jsdo?stuid=` | 与既有考试安排同源，不需要单独解析 |
| **菜单首次请求可能为空** | 单接口探测时 `listLeft.do` 返回约 2.3 KB 空 `<ul>`；全量探测（先抓门户页）返回约 16 KB 正常菜单 | 探测/客户端需先访问 `index_new.jsp` 再拉菜单，或失败重试 |
| **`checkPassword.do` 改指向** | 302 到 `calendarinfo/viewCalendarInfo.do` | 「改密提醒」不再是默认主框架页 |
| **空教室按周仍可用** | 整楼 302 KB / 227 张表 / 约 5.2 s；占用标记 467+57+21 个 | 空闲教室功能可以做，但一次只能查一天，需 7 次请求拼整周 |
| **按教室查询仍不可用** | 92 KB / 53 张表，占用标记 0 | 不要用 `roomschedule.jsdo` 取空闲教室 |
| **评教提交入口未暴露** | 评价列表所有课程均为「已评估」 | 提交接口需等到有未评估课程时再探 |
| **选课仍处关闭状态** | `elective.do` 返回「现在不能选课！」 | 只能做入口跳转/提示，不能做选课 UI |
| **校历数据量变大** | `calendarViewList.do` 从约 5.9 KB 增至约 20.6 KB | 可能包含多学期校历，解析时按表头而非固定位置 |
| **教学运行公告字段确认** | 响应头 UTF-8，26 条消息 + 周导航 | 中文乱码排查时先看响应头，不要按 GBK 解 |

---

## 4. 未探明 / 不可用清单

| 功能 | 现象 | 结论 | 何时能再探 |
| --- | --- | --- | --- |
| 选课 / 退课 | 「现在不能选课！」 | 受选课窗口控制，接口存在但不可用 | 选课开放期 |
| 教学评价提交 | 当前账号课程全部「已评估」，页面不渲染提交按钮 | 提交端点是问卷表单的 `action`（动态），web/android 已实现完整提交与核对；本轮未复测 | 有未评估课程时 |
| 等级考试报名 / 取消 | 无开放报名的考试，报名按钮 URL 由服务端渲染 | 操作接口未知 | 报名开放期 |
| 重修重考报名操作 | 只有报名窗口与已报名列表 | 报名入口未暴露 | 报名开放期 |
| 周次课表 | 「提示信息 null」 | 参数不足，非路径问题 | 从页面按钮取全参数后 |
| 校历详情 | 「提示信息」错误页 | 缺 `dateVal` | 带日期参数 |
| 学年学期列表 | 0 字节 | 缺 `yearId` | 从校历/成绩页反查 |
| 教师照片 | `For input string: ""` | 页面链接本身缺主键，接口不可用 | 系统修复后 |
| 教师课表 | 无权限错误页 | 学生账号不可用 | — |
| 课程导出 Excel | GET 404 | 必须 POST 完整条件，未验证 | 带完整表单再探 |
| 空闲教室（按教室） | 表格全空 | 数据源本身无占用标记 | — |

---

## 5. 数据源与派生关系

### 5.1 学期列表从哪里来

`calendar/showCalendarYearTerm.do` 当前不可用（0 字节）。**可用替代**：
`student/currcourse/currcourse.jsdo` 页面的 `year` / `term` 下拉，`value` 是内部 ID（如 `year=46`、`term=2`），文本是「2026」「秋」。
注意：**不能用文本当参数**，接口只认内部 ID。

### 5.2 链式参数（必须收割，不能自拼）

```
currcourse.jsdo（本学期课程）
  ├─ cid=<课程实例ID>            → querycourse/course_detail.jsdo
  ├─ userid=<教师明文ID>          → teacherinfo/showTeacherInfoItem.do
  ├─ scoreid=<成绩记录ID>         → teachingtask/schoolTeachingReportIndexStudent.do
  └─ studentId=<加密串>           → studyschedule/scheduleJump.jsp
                                        └─ 4 个培养方案视图
eva/index/resultlist.jsdo（评价列表）
  └─ verificationCode + cid + year + term + usid → eva/stat/resultstat_user.jsdo
```

这些值学期/选课变化后会失效，**每次运行都要重新从页面取**。

### 5.3 空闲教室的正确调用顺序

```
GET  roomschedulequery.jsdo                     → 取教学区选项
POST roomschedulequery.jsdo (aid)               → 取教学楼选项（POST 自身，不是 GET）
POST roomschedulequery.jsdo (aid + buildingid)  → 取教室选项
POST roomschedule_week.jsdo (aid+buildingid+room=-1+whichweek+week) → 整楼某天的占用
```

- `whichweek` = 第几周（1–26），`week` = 星期几（1–7）；任一为 `-1` 返回错误页。
- 一次只返回一天，整周 = 7 次请求。
- 占用标记：`#FF0000` 课程、`#FF6600` 课程考试、`#006600` 其它；空闲格为 `&nbsp;`。
- `roomschedule.jsdo`（按教室）没有占用标记，**不要用**。

---

## 6. 数据边界与脱敏

| 约定 | 说明 |
| --- | --- |
| `tools/probe/output/` | 已被 `.gitignore` 自忽略，**只存在于本地**，不入库、不分享 |
| 仓库内容 | 仅包含工具集与文档更新；不含任何响应样本、Cookie、学号、成绩 |
| 本文档 | 所有示例值均为占位符或系统常量，不含个人数据 |
| 二进制 | 验证码、学生照片不落盘，只记录类型/大小/哈希前缀 |
| 凭证 | `session.json` 只存 Cookie 与登录标识，属凭证文件，不入库 |

> 即使已脱敏，`output/` 仍含选课记录、课表等个人信息，不要公开分享。

---

## 7. 实现优先级建议（本轮不实现）

按「数据完整度 × 稳定性 × 用户价值」排序，仅供排期参考：

| 优先级 | 功能 | 理由 |
| --- | --- | --- |
| P0 | 成绩查询（全部/按学期） | 数据完整、参数简单、中文编码需注意 |
| P0 | 本学期课程与课表（合并/基础） | `currcourse` 是多数功能的参数源头 |
| P0 | 考试安排（近期 + 全部） | 数据稳定，分页协议固定 |
| P1 | 空教室（按周） | 数据可用，但整周需 7 次请求、单次约 5 s，需缓存 |
| P1 | 培养方案 / 学分结构 | 数据量大（最高约 450 KB），需流式或分段解析 |
| P1 | 个人信息 / 学籍信息 | 字段多且敏感，展示需裁剪 |
| P2 | 教学评价结果 | 需 `verificationCode` 收割，链路长 |
| P2 | 校历 / 教学运行公告 | 只读、稳定，适合做首页信息 |
| P3 | 重修/等级考试报名 | 当前无数据，接口未探明，先做只读展示 |
| P3 | 选课 | 当前关闭，且属高影响操作，建议先只做跳转 |
| — | DWR / 教师照片 / 按教室空教室 | 已验证不可用，不排期 |

---

## 8. 复现方式

```bash
# 1) 启动本地控制台并在浏览器登录（验证码需人看）
node tools/probe/server.mjs --open

# 2) 全量探测（串行，对教务系统压力与正常浏览相当）
#    在控制台点「开始探测」，或调用 SSE：
#    GET http://127.0.0.1:7788/api/probe/stream?depth=3&discover=true&portal=true

# 3) 空教室定向探测
node tools/probe/classroom-probe.mjs --week <第几周> --day <1-7> --building <教学楼ID>

# 4) 离线重分析（不联网）
node tools/probe/probe.mjs --analyze-only
```

产物只落在 `tools/probe/output/`，不会改动 `docs/`。
