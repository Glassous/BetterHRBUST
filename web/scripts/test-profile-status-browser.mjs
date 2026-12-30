import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import { createServer } from 'vite';

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const vectors = JSON.parse(await readFile(new URL('../../shared/testdata/profile-status.json', import.meta.url)));
const actual = await readFile(new URL('../../android/app/src/test/resources/fixtures/0015-student.myInfo.html', import.meta.url), 'utf8');
const server = await createServer({ server: { host: '127.0.0.1', port: 0 }, logLevel: 'error' });
let browser;
try {
  await server.listen();
  const url = server.resolvedUrls.local[0];
  browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || undefined, args: ['--no-sandbox', '--disable-gpu'] });
  const page = await browser.newPage({ viewport: { width: 390, height: 844 }, reducedMotion: 'reduce' });
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  await page.route('**/*', route => {
    const request = new URL(route.request().url());
    return request.origin === new URL(url).origin && !request.pathname.startsWith('/academic/') ? route.continue() : route.abort();
  });
  await page.addInitScript(() => {
    if (localStorage.getItem('profile-fixture-initialized')) return;
    localStorage.setItem('profile-fixture-initialized', '1');
    localStorage.setItem('better_hrbust_has_session', 'true');
    localStorage.setItem('better_hrbust_cached_profile', JSON.stringify({
      studentNumber: 'synthetic', internalId: 'test-internal', realName: '测试同学',
      status: '在籍（注册）'
    }));
  });
  await page.goto(url + 'profile');
  const parsed = await page.evaluate(async ({ vectors, actual }) => {
    const { parsePersonalInfo } = await import('/src/services/academic/parser.js');
    const { profileStatusFields } = await import('/src/utils/profileStatus.js');
    const { maskProfile } = await import('/src/services/ai/mask.js');
    const { useSession } = await import('/src/composables/useSession.js');
    const { academicApi: api } = await import('/src/services/academic/api.js');
    const session = useSession();
    const realProfile = parsePersonalInfo(actual);
    const p = vectors.parser.map(row => {
      const data = parsePersonalInfo(row.html);
      return [data.status, data.statusKnown, maskProfile(data).status];
    });
    const c = vectors.cache.map(row => {
      const data = profileStatusFields(row.profile);
      return [data.status, data.statusKnown, maskProfile(row.profile).status];
    });
    let response = vectors.parser[0].html;
    Object.assign(api, {
      getPersonalInfo: async () => parsePersonalInfo(response),
      getStudentContext: async () => ({ studentId: 'test-internal', year: '2026', term: '1', courses: [] }),
      getScores: async () => ({ scores: [] }), getCurriculumPlan: async () => ({ groups: [] }),
      getExams: async () => [], getCalendarInfo: async () => ({ notices: [] }),
      getTimetable: async () => ({ cells: [], unarranged: [] })
    });
    window.setProfileFixture = v => { response = v; };
    session.navigateTo('profile');
    return { p, c, realProfile: [!!realProfile.studentNumber, realProfile.status, realProfile.statusKnown],
      legacy: [session.userProfile.status, session.userProfile.statusKnown] };
  }, { vectors, actual });
  const expectation = rows => rows.map(row => [row.status, row.status !== '', row.status || null]);
  assert.deepEqual(parsed.p, expectation(vectors.parser));
  assert.deepEqual(parsed.c, expectation(vectors.cache));
  assert.deepEqual(parsed.realProfile, [true, '', false]);
  assert.deepEqual(parsed.legacy, ['', false]);
  const status = page.locator('dt').filter({ hasText: /^学籍状态$/ }).locator('..').locator('dd');
  await status.waitFor();
  assert.equal(await status.textContent(), '未记录');
  assert.equal(await page.locator('h2').filter({ hasText: '测试同学' }).locator('..').getByText('在籍（注册）', { exact: true }).count(), 0);
  const explicit = vectors.parser.find(row => row.name === 'suspended').html;
  await page.evaluate(v => window.setProfileFixture(v), explicit);
  await page.getByRole('button', { name: '同步档案' }).click();
  await page.waitForFunction(() => JSON.parse(localStorage.getItem('better_hrbust_cached_profile')).status === '休学');
  assert.equal(await status.textContent(), '休学');
  for (const width of [390, 1280]) {
    await page.setViewportSize({ width, height: 900 });
    for (const theme of ['light', 'dark']) {
      await page.evaluate(async t => { const { useTheme } = await import('/src/composables/useTheme.js'); useTheme().setTheme(t); }, theme);
      await page.waitForFunction(t => document.documentElement.classList.contains('dark') === (t === 'dark'), theme);
      assert.equal(await status.textContent(), '休学');
      assert(await status.locator('..').evaluate(el => el.scrollWidth <= el.clientWidth + 1));
    }
  }
  await page.evaluate(v => window.setProfileFixture(v), explicit.replace('synthetic', 'different-account'));
  await page.getByRole('button', { name: '同步档案' }).click();
  await page.getByText('档案拉取失败', { exact: true }).waitFor();
  assert.equal(await status.textContent(), '休学');
  assert.equal(await page.evaluate(() => JSON.parse(localStorage.getItem('better_hrbust_cached_profile')).studentNumber), 'synthetic');
  await page.evaluate(v => window.setProfileFixture(v), vectors.parser[0].html);
  await page.getByRole('button', { name: '同步档案' }).click();
  await page.waitForFunction(() => !JSON.parse(localStorage.getItem('better_hrbust_cached_profile')).statusKnown);
  assert.equal(await status.textContent(), '未记录');
  await page.reload();
  await status.waitFor();
  assert.equal(await status.textContent(), '未记录');
  assert.deepEqual(errors, []);
  console.log('Chromium: 8 parser + 9 cache vectors, original fixture, legacy profile, verified status, narrow/wide × light/dark, account mismatch, explicit refresh and reload pass');
} finally {
  if (browser) await browser.close();
  await server.close();
}
