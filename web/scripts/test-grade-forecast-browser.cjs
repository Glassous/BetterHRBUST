// Build the userscript first. All requests below are intercepted; this never contacts the school.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
(async () => {
  const browser = await chromium.launch({ headless:true, executablePath:process.env.CHROMIUM_PATH });
  try {
    const page = await browser.newPage({ viewport:{width:1440,height:950} });
    const errors = [], api = [];
    page.on('pageerror', e => errors.push(e.message));
    const entry = 'http://jwzx.hrbust.edu.cn/academic/student/currcourse/currcourse.jsdo';
    await page.route('**/*', r => {
      if (r.request().isNavigationRequest() && r.request().url() === entry) return r.fulfill({ contentType:'text/html', body:'<html><body></body></html>' });
      api.push(r.request().url());
      return r.abort();
    });
    await page.goto(entry);
    await page.evaluate(() => {
      const put = (key,x) => localStorage.setItem('better_hrbust_' + key, JSON.stringify(x));
      const d = new Date(), date = [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');
      put('has_session', true);
      put('cache_sync_meta', { lastSyncDate:date, lastSyncAt:d.getTime() });
      put('cached_profile', {studentNumber:'fixture',internalId:'100001',realName:'测试用户'});
      put('cache_scores', [{courseId:'B',courseName:'基础',score:'70',passed:true,credit:3,property:'必修',year:'2025',term:'1'}]);
      put('cache_current_courses', [
        {courseId:'S',courseName:'软件测试',credit:2,property:'必修',examWay:'分散考核：平时20%+期末60%+实验20%'},
        {courseId:'E',courseName:'摄影',credit:1,property:'任选',examWay:'考查'}
      ]);
    });
    const raw = () => page.evaluate(() => localStorage.getItem('better_hrbust_cache_scores'));
    const original = await raw();
    await page.addScriptTag({content:fs.readFileSync(path.join(__dirname,'../dist-userscript/better-hrbust.user.js'),'utf8')});
    await page.getByRole('button',{name:'成绩与GPA分析',exact:true}).click();
    const panel = page.locator('details').filter({has:page.getByText('期末要考多少？',{exact:true})});
    await panel.locator('summary').click();
    await panel.getByLabel('平时（20%）').fill('90');
    await panel.getByLabel('实验（20%）').fill('80');
    await panel.getByText('按整数分计算，期末至少要考 77 分。',{exact:true}).waitFor();
    await panel.getByLabel('期末（60%）').fill('77');
    await panel.getByText('试算总评 80.2 分',{exact:true}).waitFor();
    await panel.getByText('必修 GPA：已出分 2.00 → 试算 2.41',{exact:true}).waitFor();
    await page.setViewportSize({width:390,height:844});
    assert.equal(await panel.evaluate(el => el.scrollWidth <= el.clientWidth + 1), true);
    await panel.getByLabel('本学期课程').selectOption('1');
    await panel.getByLabel('假设总评').fill('85');
    await panel.getByText('该课没有可计入的必修学分，未试算整体 GPA。',{exact:true}).waitFor();
    await panel.getByLabel('本学期课程').selectOption('0');
    assert.equal(await panel.getByLabel('期末（60%）').inputValue(),'');
    assert.equal(await raw(),original);
    assert.deepEqual(errors,[]);
    assert.deepEqual(api,[]);
    console.log('成绩页真实入口：目标反推、总评与必修GPA、窄屏、未知权重、切课清空、零外部请求、成绩缓存未改。');
  } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode = 1; });
