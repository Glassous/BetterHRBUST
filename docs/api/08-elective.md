# 08 · 选课

选课功能位于 **`manager/electcourse/`** 下，静态课程数据位于 **`/academic/tmpfile/`** 下（JSONP 包装，实测 UTF-8）。
该模块具有明确的时间窗口：**开窗期返回完整选课工作台，闭窗期返回「错误提示：现在不能选课！」页面**。

> 本文档已依据 **2026-11-30（闭窗态）** 与 **2026-12-26（开窗态 + Android 真机实测选课链路）** 校准。所有个人数据、内部 ID 与 `scoreid` 均以占位符表示。

---

## 接口清单

| 接口（相对 `/academic/`） | 方法 | 响应 / 编码 | 说明 |
| --- | --- | --- | --- |
| `accessModule.do?moduleId=2050&groupId=&randomString=<YYYYMMDDHHmmss+6位随机>` | GET | 302 → `jumppage.jsp` | **必经入口初始化**：跳过会导致 `electiveStatus.do` / `findElectiveFinshCourse.do` 返回 `-1`（「选课超时或者达到最大在线人数！」） |
| `student/selectcoursedb/jumppage.jsp` | GET | HTML / GBK | 模块跳转页（自动提交到 `elective.do`） |
| `manager/electcourse/elective.do` | GET | HTML / UTF-8 | 选课主外壳（闭窗返回 `<title>错误提示</title>` + 「现在不能选课！」；会话超时返回 GBK `<title>登录信息失效，请重新登录！</title>`） |
| `manager/electcourse/electiveMgs.do` | GET | JSON / UTF-8 | 选课时间窗、学分/门数上限、已选汇总、控制说明（浏览器初始化时先于 `electiveStatus.do` 调用） |
| `manager/electcourse/electiveStatus.do` | GET | JSON / UTF-8 | 开关、`canAdd`、`isdel`、`adm_isdel`、`showOverflowCapability*`、`area`、`studentAreaId`（数字 `status`：`0` / `-1`） |
| `manager/electcourse/findElectiveFinshCourse.do` | GET | JSON / UTF-8 | 已选课程列表与 `visibleMap` 退课权限（注意：**字符串** `status`：`"0"` / `"-1"`） |
| `manager/electcourse/findSelectedCidList.do?prop={0\|1\|2}` | GET | CSV 纯文本 | 已修/已选 `cid` 列表（首尾带逗号） |
| `manager/electcourse/findScheduleGroupStat.do?propSc={0\|1\|2}` | GET | JSON / UTF-8 | 按课组统计历年已选学分与门数 |
| `manager/electcourse/findPropCourseMgs.do?propSc={0\|1\|2}` | GET | JSON / UTF-8 | 当前属性规则上限与未纳入规则数 |
| `manager/electcourse/findCourseStatistics.do?userid=<内部ID>` | GET | JSON / UTF-8 | 通识 A–E 类要求与已通过统计 |
| `tmpfile/s<内部ID>.json` | GET | JSONP / UTF-8 | 必修/限选待选课程（`jcallback([...])`） |
| `tmpfile/ScStuCourseFreeList.json` | GET | JSONP / UTF-8 | 全校任选待选课程 |
| `tmpfile/ScCourseArrangementList.json` | GET | JSONP / UTF-8 | 上课时间/周次/节次/地点明细（约 825 KB） |
| `tmpfile/ScStuCourseFreeRestrict.json` | GET | JSONP / UTF-8 | 19 类学生属性限制 + `classid` 黑/白名单 |
| `tmpfile/Schoolteaching.json` | GET | JSONP / UTF-8 | 任课教师明细（约 446 KB） |
| `manager/electcourse/findCoursecapabilityAmount.do` | POST | JSON / UTF-8 | 批量实时课容量/人数/余量（重复 `epid` 参数；实测 179 条约 35 ms 返回 101 条） |
| `manager/electcourse/prefindcc.do` / `findcc.do` | GET / POST | HTML / UTF-8 | 全校开课查询（分页表格 `classicLook0/1`） |
| `manager/querycourse/course_detail_view.jsdo?cid=<cid>` | GET | HTML / GBK | 选课专用课程详情 |
| `manager/teacherinfo/showSchoolTeachingTeacherInfoItem.do?epid=<epid>` | GET | HTML / UTF-8 | 选课专用教师信息 |
| `manager/electcourse/getCaptcha.do?<rand>` | GET | JPEG | 选课提交专用图形验证码（实测 `ffd8ffe0`，约 1.06–1.18 KB，5 位字符） |
| `manager/electcourse/checkCaptcha.do?captchaCode=<code>` | POST | 纯文本 | 前置校验验证码（实测返回 `true` / `false`） |
| `manager/electcourse/electiveSelectCourseAdd.do` | GET | JSON / UTF-8 | **写操作（已实测）**：批量 `?epid=a,b` 或快捷 `?pcourseid=&seq=`；外层 `status` 为字符串 `"0"`，必须以内层 `result.status` / `resultList[i].status` 判断真实成败 |
| `manager/electcourse/electiveRemovestusc.do` | GET | JSON / UTF-8 | **写操作（待 `isdel=0` 阶段实测）**：`?epid=&rollId=<scoreid>` |
| `manager/electcourse/electiveGotoPage.do` | GET | HTML / JS | 超时跳转页；带频控提示 `alert('您的访问过于频繁，如继续频繁刷新，将被强制退出系统！')` |
| `manager/electcourse/studentSelectCrgroupList.do?yearId=&termId=` | GET | HTML / UTF-8 | 课节分组设置页面 |

---

## 实测响应样本（已脱敏）

### `electiveStatus.do` 未走模块入口时
```json
{ "status": -1, "message": "选课超时或者达到最大在线人数！", "url": "./electiveGotoPage.do" }
```

### `electiveSelectCourseAdd.do` 业务失败（外层仍为 `"0"`）
```json
{
  "status": "0",
  "result": {
    "type": "2",
    "status": "1",
    "pcourseid": "<课程号>",
    "coursename": "<课程名>",
    "epid": "<epid>",
    "message": "课容量已满！"
  }
}
```

### `electiveSelectCourseAdd.do` 选课成功
```json
{
  "status": "0",
  "result": {
    "type": "1",
    "status": "0",
    "pcourseid": "<课程号>",
    "coursename": "<课程名>",
    "epid": "<epid>",
    "message": "选课成功"
  }
}
```

### `findElectiveFinshCourse.do`（`status` 为字符串）
```json
{
  "status": "0",
  "datas": {
    "scheduleScoreList": [
      {
        "epid": "<epid>",
        "scoreid": "<scoreid>",
        "pcourseid": "<课程号>",
        "coursename": "<课程名>",
        "credit": "1.5",
        "prop": "2",
        "epdel": "0",
        "courseprop": "任选"
      }
    ],
    "visibleMap": { "mVisible": "", "rVisible": "", "fVisible": "" }
  }
}
```

---

## 实测关键坑点

1. **必须先走 `accessModule.do?moduleId=2050` 初始化**：跳过该步骤时 `elective.do` 和 `electiveMgs.do` 仍会返回 HTTP 200，但 `electiveStatus.do` 与 `findElectiveFinshCourse.do` 会返回 `status: -1`（「选课超时或者达到最大在线人数！」）。客户端进入选课时应先走模块入口（302 至 `jumppage.jsp`），再依次请求 `elective.do` → `electiveMgs.do` → `electiveStatus.do`，并为 AJAX 子接口携带 `Referer`、`X-Requested-With: XMLHttpRequest` 和 `Accept: application/json, text/javascript, */*; q=0.01`。
2. **闭窗态 / 超时态 / 会话失效区分**：
   - 闭窗态：`elective.do` 返回 HTTP 200，标题「错误提示」/「提示信息」，正文「现在不能选课！」。
   - 超时 / 并发上限态：`electiveStatus.do` 返回 `status: -1` 且消息含「超时」/「最大在线」，应展示为独立的 `timeout` 状态，支持重新经模块入口进入。
   - 会话失效态：约 45 分钟后可能返回 GBK `<title>登录信息失效，请重新登录！</title>`（不含 Acegi 登录表单）。
3. **选课提交必须看内层 `result.status`**：单门失败（如「课容量已满！」）时外层 `status` 仍为字符串 `"0"`，内层 `result.status` 为 `"1"`（`type: "2"`）；成功时内层 `result.status` 为 `"0"`（`type: "1"`）。
4. **字符串 vs 数字 `status`**：`electiveStatus.do` 为数字 `0`/`-1`，`findElectiveFinshCourse.do` 与 `electiveSelectCourseAdd.do` 为字符串 `"0"`/`"1"`/`"-1"`。
5. **尾随空对象 `{}`**：`limit`、`selectcoursecontrol`、`currulecredit`、`curruleamount`、`cids`、`epids` 等数组末尾均带 `{}` 哨兵，解析层必须剔除。
6. **JSONP 编码**：`tmpfile/*.json` 无 `charset` 响应头，但实际为 **UTF-8** 字节，包裹在 `jcallback(...)` 中，切忌回退 GBK。
7. **未排课容量省略**：`findCoursecapabilityAmount.do` 会静默省略无排课记录的 `epid`，应展示为「未排课/未开放」，而非 0。
8. **5 分钟超时与退课规则**：页面内置 `selectCourseTime = "5.0"` 分钟倒计时；退课必须同时满足 `isdel == "0"`、`(adm_isdel == "1" || commitor == "0")`、`epdel != "1"` 与对应 `visibleMap.*Visible == "0"`。2026-12-26 任选轮次服务端下发 `canAdd="0", isdel="1", adm_isdel="0"`，教务原站同样无退课按钮。
9. **防刷新频控**：高频刷新 `elective.do` / `electiveGotoPage.do` 会触发 `alert('您的访问过于频繁，如继续频繁刷新，将被强制退出系统！')`，客户端禁止自动重试或轮询。

---

## 合规与安全约定

- **严禁**自动抢课、循环轮询余量、自动识别或绕过选课验证码。
- 选课/退课必须由用户**人工确认 + 人工输入验证码**后单次提交，服务端结果原样展示，不自动重试。
- CLI / 非交互环境默认拒绝选退课写操作，仅允许只读查询与 `--dry-run` 预检。
