// Build with npm run build before running. The page reads only local, synthetic school records.
const assert = require('node:assert/strict');
const {test} = require('node:test');
const fs = require('node:fs/promises');
const path = require('node:path');
const {chromium} = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const dist = path.resolve(process.env.BTH_COURSE_BRIEF_DIST || path.join(__dirname, '../dist'));
const origin = 'https://courses.fixture.test';
const mime = {'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml'};

function seed() {
  localStorage.setItem('better_hrbust_has_session','true');
  localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:new Date().toLocaleDateString('en-CA')}));
  localStorage.setItem('better_hrbust_cache_current_courses',JSON.stringify([
    {courseId:'QA',courseName:'软件质量',examWay:'平时 20% ＋ 期末 60% ＋ 实验 20%'},
    {courseId:'DE',courseName:'设计模式'}, {courseId:'ZZ',courseName:'离散数学'}
  ]));
  localStorage.setItem('better_hrbust_cache_scores',JSON.stringify([{courseId:'OLD',courseName:'设计模式'}]));
  localStorage.setItem('better_hrbust_cache_exams',JSON.stringify([
    {courseId:'QA',courseName:'软件质量',time:'2026-12-29 18:00--19:40',location:'旧考场'},
    {courseId:'QA',courseName:'软件质量',time:'2026-12-30 15:30--17:10',location:'西区 H407'},
    {courseId:'QA',courseName:'软件质量',time:'2027-01-05 10:10--11:50',location:'后续场次'},
    {courseId:'',courseName:'设计模式',time:'2027-01-10',location:'未确认的同名考场'},
    {courseId:'',courseName:'离散数学',time:'待定'}
  ]));
}

test('course page pairs a cached assessment with the right exam across identifiers and time changes',async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM_PATH || undefined});
  try {
    for (const [width,theme] of [[320,'light'],[390,'light'],[390,'dark'],[1280,'light'],[1280,'dark']]) {
      const ctx = await browser.newContext({colorScheme:theme,timezoneId:'America/Los_Angeles',reducedMotion:'reduce',viewport:{width,height:920},serviceWorkers:'block'});
      const external = [], errors = [];
      await ctx.addInitScript(seed);
      await ctx.route('**/*',async route => {
        const url = new URL(route.request().url());
        if(url.origin !== origin) {external.push(url.origin);return route.abort();}
        const relative = ['/course','/exam'].includes(url.pathname) ? 'index.html' : url.pathname.slice(1);
        try {return await route.fulfill({body:await fs.readFile(path.join(dist,relative)),contentType:mime[path.extname(relative)] || 'application/octet-stream'});}
        catch {return route.fulfill({status:404,body:'Test fixture'});}
      });
      const page = await ctx.newPage();
      page.setDefaultTimeout(3500);
      await page.clock.install({time:new Date('2026-12-30T15:25:00+08:00')});
      page.on('pageerror',err => errors.push(err.message));
      await page.goto(origin+'/course');
      await page.getByText('平时 20% ＋ 期末 60% ＋ 实验 20%',{exact:true}).waitFor();
      await page.getByText('西区 H407',{exact:true}).waitFor();
      await page.getByText('同名课程，缺少可核对的课程号',{exact:true}).waitFor();
      await page.getByText('已列入考试日程，时间待定',{exact:true}).waitFor();
      assert.equal(await page.getByText('未确认的同名考场',{exact:true}).count(),0);
      assert.equal(await page.getByText('旧考场',{exact:true}).count(),0);
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
      if(process.env.BTH_COURSE_BRIEF_AUDIT) await page.screenshot({path:path.join(process.env.BTH_COURSE_BRIEF_AUDIT,`course-brief-${width}-${theme}.png`)});
      await page.clock.fastForward(6*60*1000);
      await page.getByText('正在考试',{exact:true}).waitFor();
      await page.clock.fastForward(101*60*1000);
      await page.getByText('后续场次',{exact:true}).waitFor();
      assert.equal(await page.getByText('西区 H407',{exact:true}).count(),0);
      await page.getByRole('button',{name:'核对考试日程'}).click();
      assert.equal(new URL(page.url()).pathname,'/exam');
      assert.deepEqual(errors,[]);
      assert.deepEqual(external,[]);
      await ctx.close();
    }
  } finally { await browser.close(); }
});
