// Run npm run build first; all records live in an isolated browser context.
const { test } = require('node:test');
const assert = require('node:assert/strict'),
  path = require('node:path'),
  fs = require('node:fs/promises');
const { chromium } = require(
  process.env.PLAYWRIGHT_MODULE_PATH || 'playwright'
);
const origin = 'https://plan.fixture.test',
  dist = path.resolve(__dirname, '../dist');
const mime = {
  '.html': 'text/html',
  '.css': 'text/css',
  '.js': 'application/javascript',
  '.svg': 'image/svg+xml'
};
const courses = [
  { code: 'A', name: '数据库原理', credit: 3, property: '限选' },
  { code: 'B', name: '数据库原理', credit: 1, property: '限选' }
];
const groups = [
  {
    id: 'G',
    name: '专业选修',
    requiredCredits: 3,
    requiredCourses: 2,
    property: '限选',
    courses
  },
  {
    id: 'H',
    name: '实验课',
    requiredCredits: 1,
    requiredCourses: 1,
    courses: []
  }
];
const scores = [
  {
    courseId: 'A',
    courseName: '数据库原理',
    credit: 3,
    score: '80',
    passed: true,
    property: '限选'
  }
];
test('培养方案实际入口：课组达到学分仍缺一门，同名异号不点绿', async () => {
  const browser = await chromium.launch({
    executablePath: process.env.CHROMIUM_PATH || undefined
  });
  try {
    for (const [width, scheme, pending, major = '信息与计算科学'] of [
      [320, 'light', false],
      [390, 'dark', false],
      [1280, 'light', false],
      [1280, 'dark', true],
      [390, 'light', false, '软件工程'],
      [320, 'dark', false, '']
    ]) {
      const ctx = await browser.newContext({
        colorScheme: scheme,
        reducedMotion: 'reduce',
        viewport: { width, height: 920 },
        serviceWorkers: 'block'
      });
      const errors = [],
        external = [];
      await ctx.addInitScript(
        ({ groups, scores, major }) => {
          if (major) localStorage.setItem('better_hrbust_cached_profile', JSON.stringify({major}));
          localStorage.setItem('better_hrbust_has_session', 'true');
          localStorage.setItem(
            'better_hrbust_cache_sync_meta',
            JSON.stringify({
              lastSyncDate: new Date().toLocaleDateString('en-CA')
            })
          );
          localStorage.setItem(
            'better_hrbust_cache_program_plan',
            JSON.stringify({ groups, totalRequiredCredits: 16 })
          );
          localStorage.setItem(
            'better_hrbust_cache_scores',
            JSON.stringify(scores)
          );
        },
        {
          groups,
          major,
          scores: pending
            ? [{ ...scores[0], score: '待出分', passed: false, pending: true }]
            : scores
        }
      );
      await ctx.route('**/*', async (route) => {
        const u = new URL(route.request().url());
        if (u.origin !== origin) {
          external.push(u.origin);
          return route.abort();
        }
        if (
          u.pathname.startsWith('/src/') ||
          u.pathname === '/shared/school-calendar.json'
        ) {
          const base = u.pathname.startsWith('/src/')
            ? path.resolve(__dirname, '..')
            : path.resolve(__dirname, '../..');
          const file = path.join(base, u.pathname);
          return route.fulfill({
            body: await fs.readFile(file),
            contentType: u.pathname.endsWith('.json')
              ? 'application/json'
              : 'application/javascript'
          });
        }
        const f =
          u.pathname === '/program' ? 'index.html' : u.pathname.slice(1);
        try {
          await route.fulfill({
            body: await fs.readFile(path.join(dist, f)),
            contentType: mime[path.extname(f)] || 'application/octet-stream'
          });
        } catch {
          await route.fulfill({ status: 404, body: 'fixture' });
        }
      });
      const page = await ctx.newPage();
      page.on('pageerror', (e) => errors.push(e.message));
      page.setDefaultTimeout(5000);
      await page.goto(origin + '/program');
      const sample = await fs.readFile(
        path.resolve(
          __dirname,
          '../../shared/parity/scenarios/plan-group-membership.html'
        ),
        'utf8'
      );
      const parsed = await page.evaluate(async (html) => {
        const { parseCurriculumPlan } =
          await import('/src/services/academic/parser.js');
        return Object.fromEntries(
          parseCurriculumPlan(html).groups.map((g) => [
            g.id || g.name,
            g.courses.map((c) => c.code)
          ])
        );
      }, sample);
      assert.deepEqual(parsed, {
        G: ['A', 'B'],
        H: ['X'],
        P: ['LAB'],
        专业选修: ['NO-DUP'],
        Z: ['NO-MATCH'],
        未归类课程: ['NO-GROUP']
      });
      if (pending) {
        await page
          .getByText('暂无已公布成绩可核对', { exact: true })
          .first()
          .waitFor();
        assert.equal(
          await page.getByText('按已出成绩还差 1 门', { exact: true }).count(),
          0
        );
      } else if (major !== '信息与计算科学') {
        await page.getByText('教务门数与软件工程旧版的 4 门口径不同，需核对本届方案', {exact:true}).waitFor();
        assert.equal(await page.getByText('按已出成绩还差 1 门',{exact:true}).count(),0);
        assert.equal(await page.getByText('已达到本组列明的要求',{exact:true}).count(),0);
      } else {
        await page.getByText('按已出成绩还差 1 门', { exact: true }).waitFor();
        await page
          .getByText('课组要求或课程归属待核对', { exact: true })
          .waitFor();
        const button = page.getByRole('button', {
          name: '查看课组内课程（2 门）'
        });
        assert.equal(await button.getAttribute('aria-expanded'), 'false');
        assert.ok(await button.evaluate(el => el.offsetHeight >= 44));
        await button.click();
        assert.equal(
          await page
            .getByRole('button', { name: '收起课组课程明细' })
            .getAttribute('aria-expanded'),
          'true'
        );
        await page.getByText('已通过', { exact: true }).waitFor();
        await page.getByText('暂无通过记录', { exact: true }).waitFor();
      }
      assert.ok(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= innerWidth
        )
      );
      if (process.env.BTH_PLAN_AUDIT)
        await page.screenshot({
          path: path.join(
            process.env.BTH_PLAN_AUDIT,
            'plan-' + width + '-' + scheme + '.png'
          )
        });
      assert.deepEqual(errors, []);
      assert.deepEqual(external, []);
      await ctx.close();
    }
  } finally {
    await browser.close();
  }
});
