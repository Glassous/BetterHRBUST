#!/usr/bin/env node
/**
 * BetterHRBUST 宣传片专用 Web 端模拟脱敏截图脚本
 *
 * 复用 web/ Vite 开发服务器 + playwright-core，注入 100% 合成脱敏教务数据
 * （林同学 / 2401234567），自动采集多页面深浅双色高清截图到 promo/assets/screens/web/。
 */
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const promoRoot = path.resolve(here, '..');
const repoRoot = path.resolve(promoRoot, '..');
const webRoot = path.join(repoRoot, 'web');
const outDir = path.join(promoRoot, 'assets', 'screens', 'web');
const PORT = Number(process.env.PROMO_WEB_PORT || 5197);
const BASE_URL = `http://127.0.0.1:${PORT}`;

const requireFromWeb = createRequire(path.join(webRoot, 'package.json'));
const { chromium } = requireFromWeb('playwright-core');

function resolveBrowserExecutable() {
  const candidates = [
    process.env.CAPTURE_BROWSER_PATH,
    'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    chromium.executablePath()
  ].filter(Boolean);
  return candidates.find((c) => existsSync(c));
}

function todayKey() {
  const d = new Date();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${day}`;
}

function futureDate(daysAhead) {
  const d = new Date(Date.now() + daysAhead * 86400 * 1000);
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${day}`;
}

function combineCell(day, sectionIndex, courseName, courseSeq, location, teacher, extra = {}) {
  return {
    id: `${day}-${sectionIndex}-${courseName}`,
    courseId: `DEMO${courseSeq}`,
    day,
    sectionIndex,
    sectionLabel: `第${sectionIndex}大节`,
    courseName,
    courseSeq,
    location,
    teacher,
    weeks: '1-18周',
    hoursType: '讲课学时',
    ...extra
  };
}

const combineCells = [
  combineCell(1, 1, '高等数学 A(上)', '01', '示例楼A-101', '张老师'),
  combineCell(1, 3, '计算机网络', '04', '示例楼B-203', '陈老师'),
  combineCell(2, 1, '大学英语（三）', '03', '示例楼C-201', '李老师'),
  combineCell(2, 2, '操作系统', '05', '示例楼A-205', '林老师'),
  combineCell(3, 1, '软件工程', '06', '示例楼C-301', '陈老师'),
  combineCell(3, 2, '数据结构', '02', '示例楼A-110', '教师庚'),
  combineCell(4, 2, '算法设计与分析', '07', '示例楼A-112', '教师庚'),
  combineCell(4, 4, '数字逻辑', '08', '示例楼B-305', '郑老师'),
  combineCell(5, 1, '离散数学', '09', '示例楼A-201', '吴老师'),
  combineCell(5, 2, '操作系统', '05', '示例楼A-205', '林老师')
];

const baseCells = combineCells.flatMap((cell) => {
  const baseStart = (cell.sectionIndex - 1) * 2 + 1;
  return [baseStart, baseStart + 1].map((period) => ({
    ...cell,
    id: `${cell.id}-base${period}`,
    sectionIndex: period,
    sectionLabel: `第${period}节`
  }));
});

const mockScores = [
  { year: '2024', term: '秋', courseId: 'DEMO00', courseName: 'C 语言程序设计', courseGroup: '学科基础课程', score: '92', credit: 3.5, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2024', term: '秋', courseId: 'DEMO10', courseName: '线性代数', courseGroup: '学科基础课程', score: '88', credit: 3, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2025', term: '春', courseId: 'DEMO01', courseName: '高等数学 A(上)', courseGroup: '学科基础课程', score: '94', credit: 5, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2025', term: '春', courseId: 'DEMO02', courseName: '数据结构', courseGroup: '学科基础课程', score: '96', credit: 4, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2025', term: '春', courseId: 'DEMO03', courseName: '离散数学', courseGroup: '学科基础课程', score: '90', credit: 3, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2025', term: '秋', courseId: 'DEMO04', courseName: '计算机网络', courseGroup: '专业核心课程', score: '91', credit: 3, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2025', term: '秋', courseId: 'DEMO05', courseName: '操作系统', courseGroup: '专业核心课程', score: '89', credit: 3, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2025', term: '秋', courseId: 'DEMO06', courseName: '软件工程', courseGroup: '专业核心课程', score: '93', credit: 3, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2026', term: '春', courseId: 'DEMO11', courseName: '工程伦理与实践', courseGroup: '专业核心课程', score: '优秀', credit: 2, property: '必修', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2026', term: '春', courseId: 'DEMO07', courseName: '算法设计与分析', courseGroup: '专业选修课', score: '96', credit: 2, property: '限选', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2026', term: '春', courseId: 'DEMO08', courseName: '人机交互导论', courseGroup: '通识选修E类', score: '95', credit: 2, property: '任选', examType: '正常考试', remark: '', passed: true, pending: false },
  { year: '2026', term: '春', courseId: 'DEMO12', courseName: '中国近代艺术赏析', courseGroup: '通识选修A类', score: '92', credit: 2, property: '任选', examType: '正常考试', remark: '', passed: true, pending: false }
];

const mockPlan = {
  totalRequiredCredits: 160,
  groups: [
    {
      id: '1', name: '学科基础课程', property: '必修', requiredCredits: 42, requiredCourses: 11, earnedCredits: 32.5, passedCourses: 8,
      courses: [
        { code: 'DEMO01', name: '高等数学 A(上)', credit: 5, hours: 80, property: '必修', passed: true },
        { code: 'DEMO02', name: '数据结构', credit: 4, hours: 64, property: '必修', passed: true },
        { code: 'DEMO03', name: '离散数学', credit: 3, hours: 48, property: '必修', passed: true }
      ]
    },
    {
      id: '2', name: '专业核心课程', property: '必修', requiredCredits: 34, requiredCourses: 10, earnedCredits: 24, passedCourses: 7,
      courses: [
        { code: 'DEMO04', name: '计算机网络', credit: 3, hours: 48, property: '必修', passed: true },
        { code: 'DEMO05', name: '操作系统', credit: 3, hours: 48, property: '必修', passed: true },
        { code: 'DEMO06', name: '软件工程', credit: 3, hours: 48, property: '必修', passed: true }
      ]
    },
    {
      id: '3', name: '专业选修课（软件工程）', property: '限选', requiredCredits: 10, requiredCourses: 4, earnedCredits: 6, passedCourses: 3,
      courses: [
        { code: 'DEMO07', name: '算法设计与分析', credit: 2, hours: 32, property: '限选', passed: true }
      ]
    },
    {
      id: '4', name: '通识选修课（A-E类）', property: '任选', requiredCredits: 8, requiredCourses: 4, earnedCredits: 4, passedCourses: 2,
      courses: [
        { code: 'DEMO08', name: '人机交互导论', credit: 2, hours: 32, property: '任选', passed: true },
        { code: 'DEMO12', name: '中国近代艺术赏析', credit: 2, hours: 32, property: '任选', passed: true }
      ]
    }
  ]
};

const mockExams = [
  { courseId: 'DEMO04', courseName: '计算机网络', time: `${futureDate(5)} 09:00-11:00`, location: '示例楼B-203 · 18号', property: '正常考试' },
  { courseId: 'DEMO05', courseName: '操作系统', time: `${futureDate(11)} 14:00-16:00`, location: '示例楼A-205 · 07号', property: '正常考试' },
  { courseId: 'DEMO06', courseName: '软件工程', time: `${futureDate(16)} 09:00-11:00`, location: '示例楼C-301 · 24号', property: '正常考试' }
];

const mockNotices = [
  { title: '关于本学期期末考试日程与考场查询的通知', content: '请各位同学提前核对考试时间、考场与座位号，携带校园卡与身份证准时参加考试。', date: '' },
  { title: '关于开放本学期本科教学质量评价的通知', content: '教学评价通道已开放，请在规定窗口期内完成本学期全部修读课程的教学评价。', date: '' },
  { title: '关于选修课退补选及培养方案学分核对提醒', content: '请同学对照培养方案核对必修与限选学分修读进度。', date: '' }
];

const TASK_LIST_HTML = `<!doctype html><html><head><meta charset="utf-8"><title>eva</title></head><body>
<table class="infolist_tab">
  <tr><th>教师</th><th>课程</th><th>状态</th><th>操作</th></tr>
  <tr><td>张老师</td><td>高等数学 A(上)</td><td>未评估</td><td><a href="/academic/eva/index/questionnaire.jsdo?task=1">进入评价</a></td></tr>
  <tr><td>教师庚</td><td>数据结构</td><td>未评估</td><td><a href="/academic/eva/index/questionnaire.jsdo?task=2">进入评价</a></td></tr>
  <tr><td>陈老师</td><td>计算机网络</td><td>未评估</td><td><a href="/academic/eva/index/questionnaire.jsdo?task=3">进入评价</a></td></tr>
  <tr><td>林老师</td><td>操作系统</td><td>已评估</td><td><a href="/academic/eva/stat/resultstat_user.jsdo?task=4">查看结果</a></td></tr>
  <tr><td>陈老师</td><td>软件工程</td><td>已评估</td><td><a href="/academic/eva/stat/resultstat_user.jsdo?task=5">查看结果</a></td></tr>
</table>
</body></html>`;

const QUESTIONNAIRE_HTML = `<!doctype html><html><head><meta charset="utf-8"><title>questionnaire</title></head><body>
<form method="post" action="/academic/eva/index/submit.jsdo" enctype="application/x-www-form-urlencoded">
  <input type="hidden" name="token" value="mock_token_230" />
  <table>
    <tr><td>1. 教学态度认真，备课充分，精神饱满</td><td>
      <input type="radio" name="q1" value="5" id="q1_5"><label for="q1_5">优秀</label>
      <input type="radio" name="q1" value="4" id="q1_4"><label for="q1_4">良好</label>
      <input type="radio" name="q1" value="3" id="q1_3"><label for="q1_3">中等</label>
    </td></tr>
    <tr><td>2. 教学内容充实，重点难点突出，条理清晰</td><td>
      <input type="radio" name="q2" value="5" id="q2_5"><label for="q2_5">优秀</label>
      <input type="radio" name="q2" value="4" id="q2_4"><label for="q2_4">良好</label>
      <input type="radio" name="q2" value="3" id="q2_3"><label for="q2_3">中等</label>
    </td></tr>
    <tr><td>3. 注重启发式教学，课堂互动良好</td><td>
      <input type="radio" name="q3" value="5" id="q3_5"><label for="q3_5">优秀</label>
      <input type="radio" name="q3" value="4" id="q3_4"><label for="q3_4">良好</label>
      <input type="radio" name="q3" value="3" id="q3_3"><label for="q3_3">中等</label>
    </td></tr>
    <tr><td>对本课程教师教学的意见或建议</td><td><textarea name="comment" maxlength="200"></textarea></td></tr>
  </table>
</form>
</body></html>`;

function buildSeed(theme = 'light') {
  return {
    better_hrbust_has_session: 'true',
    better_hrbust_cached_profile: JSON.stringify({
      internalId: '2401234567',
      studentNumber: '2401234567',
      name: '林同学',
      realName: '林同学',
      college: '计算机科学与技术学院',
      major: '软件工程',
      grade: '2024级',
      className: '软件24-1'
    }),
    better_hrbust_last_login_at: String(Date.now()),
    better_hrbust_theme: theme,
    better_hrbust_cache_sync_meta: JSON.stringify({
      lastSyncAt: Date.now() - 8 * 60 * 1000,
      lastSyncDate: todayKey(),
      lastError: ''
    }),
    better_hrbust_cache_timetable: JSON.stringify({ cells: combineCells, unarranged: [] }),
    better_hrbust_cache_timetable_base: JSON.stringify({ cells: baseCells, unarranged: [] }),
    better_hrbust_cache_timetable_reschedules: JSON.stringify([
      {
        id: 'resched_promo',
        week: 17,
        sourceMatch: {
          cellId: '3-2-数据结构',
          courseId: 'DEMO02',
          courseName: '数据结构',
          courseSeq: '02',
          originDay: 3,
          originCombineSection: 2,
          originBaseSections: [3, 4],
          originLocation: '示例楼A-110',
          originTeacher: '教师庚'
        },
        targetDay: 4,
        targetSectionMode: 'combine',
        targetCombineSection: 3,
        targetBaseSection: 5,
        location: '示例楼B-405',
        teacher: '教师庚',
        note: '单周临时调课',
        createdAt: Date.now() - 20 * 3600 * 1000,
        updatedAt: Date.now() - 20 * 3600 * 1000
      }
    ]),
    better_hrbust_cache_timetable_custom: JSON.stringify([
      {
        id: 'custom_promo_lab',
        kind: 'custom',
        category: 'lab',
        courseName: '数字逻辑实验',
        location: '实验楼 B304',
        teacher: '郑老师',
        week: 17,
        day: 4,
        timeMode: 'custom',
        slotType: 'combine',
        slotPeriod: 4,
        slotSpan: 1,
        startTime: '15:30',
        endTime: '17:10',
        note: '单周实验',
        createdAt: Date.now() - 4 * 86400 * 1000,
        updatedAt: Date.now() - 4 * 86400 * 1000
      }
    ]),
    better_hrbust_cache_scores: JSON.stringify(mockScores),
    better_hrbust_cache_score_years: JSON.stringify(['2024', '2025', '2026']),
    better_hrbust_cache_program_plan: JSON.stringify(mockPlan),
    better_hrbust_cache_exams: JSON.stringify(mockExams),
    better_hrbust_cache_notices: JSON.stringify(mockNotices),
    better_hrbust_cache_current_courses: JSON.stringify(
      combineCells.slice(0, 6).map((c) => ({
        courseId: c.courseId,
        courseName: c.courseName,
        courseSeq: c.courseSeq,
        credit: 3,
        teacher: c.teacher
      }))
    ),
    better_hrbust_timetable_only_current_week: 'false'
  };
}

async function waitForServer(url, timeoutMs = 60_000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      const res = await fetch(url);
      if (res.ok) return;
    } catch {}
    await sleep(300);
  }
  throw new Error(`Web dev server did not start within ${timeoutMs}ms`);
}

function stopProcess(child) {
  if (!child || child.killed) return;
  if (process.platform === 'win32') {
    spawn('taskkill', ['/pid', String(child.pid), '/T', '/F'], { stdio: 'ignore' });
  } else {
    child.kill('SIGTERM');
  }
}

async function captureSet(browser, theme, shots) {
  const seed = buildSeed(theme);
  for (const shot of shots) {
    const context = await browser.newContext({
      viewport: shot.viewport,
      deviceScaleFactor: 2
    });
    await context.addInitScript((entries) => {
      for (const [k, v] of Object.entries(entries)) {
        localStorage.setItem(k, v);
      }
    }, seed);

    const page = await context.newPage();
    page.on('console', (msg) => {
      if (msg.type() === 'error') console.warn('[web console]', msg.text());
    });
    await page.route((u) => u.pathname.startsWith('/academic/'), async (route) => {
      const url = route.request().url();
      if (url.includes('questionnaire.jsdo')) {
        await route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: QUESTIONNAIRE_HTML });
      } else if (url.includes('/eva/')) {
        await route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: TASK_LIST_HTML });
      } else {
        await route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: '<html><body></body></html>' });
      }
    });

    await page.goto(`${BASE_URL}${shot.route}`, { waitUntil: 'networkidle' });
    await page.waitForSelector('#app *', { timeout: 15_000 });
    await page.evaluate(() => document.fonts?.ready);
    await sleep(900);

    if (shot.afterLoad) {
      await shot.afterLoad(page);
      await sleep(500);
    }

    const outPath = path.join(outDir, shot.file);
    await page.screenshot({ path: outPath });
    console.log(`[web] captured ${shot.file}`);
    await context.close();
  }
}

async function main() {
  mkdirSync(outDir, { recursive: true });
  const viteBin = path.join(webRoot, 'node_modules', 'vite', 'bin', 'vite.js');
  const server = spawn(process.execPath, [viteBin, '--port', String(PORT), '--strictPort', '--host', '127.0.0.1'], {
    cwd: webRoot,
    stdio: 'ignore',
    env: { ...process.env, BROWSER: 'none' }
  });

  let browser;
  try {
    await waitForServer(BASE_URL);
    browser = await chromium.launch({ headless: true, executablePath: resolveBrowserExecutable() });

    await captureSet(browser, 'light', [
      { route: '/', file: 'web-dashboard-light.png', viewport: { width: 1280, height: 820 } },
      { route: '/timetable', file: 'web-timetable-light.png', viewport: { width: 1360, height: 880 } },
      { route: '/score', file: 'web-score-light.png', viewport: { width: 1280, height: 860 } },
      { route: '/program', file: 'web-program-light.png', viewport: { width: 1280, height: 860 } },
      { route: '/resources', file: 'web-resources-light.png', viewport: { width: 1280, height: 840 } },
      { route: '/process', file: 'web-process-light.png', viewport: { width: 1280, height: 840 } },
      {
        route: '/evaluation',
        file: 'web-evaluation-light.png',
        viewport: { width: 1280, height: 840 },
        afterLoad: async (page) => {
          const btn = page.getByRole('button', { name: /读取问卷|刷新列表/ }).first();
          if (await btn.count()) {
            await btn.click().catch(() => {});
          }
        }
      },
      { route: '/score', file: 'web-mobile-score-light.png', viewport: { width: 430, height: 860 } },
      { route: '/resources', file: 'web-mobile-resources-light.png', viewport: { width: 430, height: 860 } }
    ]);

    await captureSet(browser, 'dark', [
      { route: '/', file: 'web-dashboard-dark.png', viewport: { width: 1280, height: 820 } },
      { route: '/score', file: 'web-score-dark.png', viewport: { width: 1280, height: 860 } },
      { route: '/process', file: 'web-process-dark.png', viewport: { width: 1280, height: 840 } }
    ]);
  } finally {
    if (browser) await browser.close();
    stopProcess(server);
  }
}

main().catch((err) => {
  console.error(err);
  process.exitCode = 1;
});
