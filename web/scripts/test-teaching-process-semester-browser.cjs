// Build web, then run node --test scripts/test-teaching-process-semester-browser.cjs.
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const {test} = require('node:test');
const {chromium} = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const dist = path.resolve(process.env.BTH_PROCESS_DIST || path.join(__dirname,'../dist'));
const site = 'https://process.fixture.test';
const mime = {'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml'};

async function visit(browser,day,width,theme) {
  const ctx = await browser.newContext({serviceWorkers:'block',colorScheme:theme,reducedMotion:'reduce',timezoneId:'Asia/Shanghai',viewport:{width,height:900}});
  const page = await ctx.newPage();
  page.setDefaultTimeout(3000);
  await page.clock.setFixedTime(new Date(day+'T12:00:00+08:00'));
  await ctx.route('**/*',async route => {
    const uri = new URL(route.request().url());
    if (uri.origin!==site) return route.abort();
    const relative=uri.pathname==='/process'?'index.html':uri.pathname.slice(1);
    try { return await route.fulfill({body:await fs.readFile(path.join(dist,relative)),contentType:mime[path.extname(relative)] || 'application/octet-stream'}); }
    catch { return route.fulfill({status:404,body:'Offline fixture'}); }
  });
  await page.goto(site+'/process');
  await page.getByRole('button',{name:'选择学期',exact:true}).waitFor();
  return {ctx,page};
}

test('past / upcoming semester status is independent of whether a class is pinned', async () => {
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined});
  try {
    for (const [day,width,theme,upcoming] of [['2026-12-30',390,'dark',false],['2026-08-24',1280,'light',true]]) {
      const {ctx,page}=await visit(browser,day,width,theme);
      if (!upcoming) {
        await page.getByRole('button',{name:'更早的学期'}).click();
        assert.equal(await page.getByText('校历已进入新学期，本页尚未收录新学期的进程表').count(),0,
          'browsing history must not claim the current semester has no data');
      }
      const label = upcoming?'该学期尚未开始':'该学期已结束';
      const boundary = upcoming?'第一周从 2026-08-31 开始':'最后一周结束于 2026-08-23';
      await page.getByRole('heading',{name:label,exact:true}).waitFor();
      assert.ok((await page.getByText(boundary,{exact:false}).count())>0);
      await page.getByRole('button',{name:'指定我的班级'}).click();
      const dialog=page.getByRole('dialog',{name:'指定我的班级'});
      await dialog.locator('button').filter({hasText:/材型/}).first().click();
      await dialog.waitFor({state:'hidden'});
      await page.getByRole('heading',{name:label,exact:true}).waitFor();
      await page.getByText(boundary+'。',{exact:true}).waitFor();
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
      if(process.env.BTH_PROCESS_AUDIT) {
        await page.screenshot({path:path.join(process.env.BTH_PROCESS_AUDIT,'term-'+theme+'-'+width+'.png')});
      }
      if(!upcoming){
        await page.getByRole('button',{name:'回到本学期'}).click();
        assert.match(await page.getByRole('button',{name:'选择学期'}).innerText(),/26-27.*当前/);
      }
      await ctx.close();
    }
    const {ctx,page}=await visit(browser,'2027-03-15',390,'light');
    await page.getByText('校历已进入新学期，本页尚未收录新学期的进程表').waitFor();
    await page.getByRole('heading',{name:'该学期已结束',exact:true}).waitFor();
    await page.getByRole('button',{name:'更早的学期'}).click();
    await page.getByRole('button',{name:'回到最新进程表'}).click();
    await page.getByText('最后一周结束于 2027-02-28。',{exact:false}).waitFor();
    // Simulate a suspended tab returning in a different semester, without a page reload.
    await page.clock.setFixedTime(new Date('2026-11-18T12:00:00+08:00'));
    await page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));
    await page.getByText('第 12 / 26 周', {exact:true}).first().waitFor();
    assert.equal(await page.getByRole('heading',{name:'该学期已结束',exact:true}).count(),0);
    await ctx.close();
  } finally {await browser.close();}
});
