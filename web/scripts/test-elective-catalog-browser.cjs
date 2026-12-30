// npm run build && node scripts/test-elective-catalog-browser.cjs (optionally set CHROMIUM_PATH).
// Serves the production UI with local academic responses. No real course is selected or dropped.
const assert = require('node:assert/strict');
const { test } = require('node:test');
const fs = require('node:fs/promises');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');

const origin = 'https://bth.test';
const dist = path.resolve(__dirname, '../dist');
const mime = { '.html':'text/html', '.js':'text/javascript', '.css':'text/css', '.svg':'image/svg+xml' };
const deferred = () => { let resolve; const promise = new Promise(r => { resolve = r; }); return { promise, resolve }; };
function catalog(name, page = 1) {
  const cells = ['CS101','01',name,'2','选修','计算机学院','西区','','','','','','60','17'];
  const row = name ? '<tr>'+cells.map(x => '<td>'+x+'</td>').join('')+'</tr>' : '';
  return '<select name="depid"><option value="1">全部</option><option value="2">计算机学院</option></select>'
    + '<table class="datalist">'+row+'</table>共<b>'+(name ? 40 : 0)+'</b>条，<b>'+page+'</b>/<b>'+(name ? 2 : 1)+'</b>页';
}

for (const [width, colorScheme] of [[360,'light'],[360,'dark'],[1280,'light'],[1280,'dark']]) {
  test('elective catalog keeps its submitted query and rejects stale responses: '+width+' / '+colorScheme, {timeout:30000}, async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || undefined });
    try {
      const ctx = await browser.newContext({ viewport:{width,height:800},colorScheme,serviceWorkers:'block' });
      await ctx.addInitScript(() => {
        localStorage.setItem('better_hrbust_has_session','true');
        localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:new Date().toLocaleDateString('en-CA')}));
      });
      const stale = new Map(), seen = [], unexpectedWrites = [];
      await ctx.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (url.origin !== origin) return route.abort();
        const pathname = url.pathname;
        if (pathname.endsWith('/elective.do')) return route.fulfill({contentType:'text/html',body:'<title>错误提示</title><p>现在不能选课！</p>'});
        if (pathname.endsWith('/accessModule.do')) return route.fulfill({contentType:'text/html',body:'<title>教务</title>'});
        if (pathname.endsWith('/findcc.do')) {
          const f = new URLSearchParams(route.request().postData());
          const query = f.get('cname'), page = Number(f.get('pagingPage'));
          seen.push({query, page, depId:f.get('depid')});
          const hold = stale.get(query);
          if (hold) {hold.started.resolve(); await hold.release.promise;}
          const status = query === '网络失败' || query === '慢错误' ? 503 : 200;
          return route.fulfill({status,contentType:'text/html',body:catalog(query === '空条件' ? '' : (query || '默认')+'结果'+page,page)});
        }
        if (pathname.startsWith('/academic/')) {
          if (/SelectCourseAdd|Removestusc/i.test(pathname)) unexpectedWrites.push(pathname);
          return route.fulfill({status:404,body:'Unconfigured academic fixture'});
        }
        const relative = pathname === '/elective' ? 'index.html' : pathname.slice(1);
        try {return route.fulfill({contentType:mime[path.extname(relative)] || 'application/octet-stream', body:await fs.readFile(path.join(dist,relative))});}
        catch {return route.fulfill({status:404,body:'Not found'});}
      });
      const page = await ctx.newPage();
      const errors = [];
      page.on('pageerror', e => errors.push(e.message));
      page.setDefaultTimeout(5000);
      await page.goto(origin+'/elective');
      const text = s => page.getByText(s,{exact:false});
      await text('默认结果1').waitFor();
      assert.equal(await page.evaluate(() => document.documentElement.classList.contains('dark')),colorScheme === 'dark');
      const input = page.getByPlaceholder('课程号或课程名');
      const next = page.getByRole('button',{name:'下一页'});
      // A next-page click belongs to the shown results, even when the next query is already being typed.
      await input.fill('未提交'); await page.locator('select').filter({has:page.locator('option[value="2"]')}).selectOption('2');
      await Promise.all([page.waitForResponse(res=>res.url().endsWith('/findcc.do')), next.click()]);
      assert.deepEqual(seen.at(-1),{query:'',page:2,depId:'1'});
      await text('默认结果2').waitFor();
      for (const old of ['慢结果','慢错误']) {
        const hold = {started:deferred(),release:deferred()}; stale.set(old,hold);
        await input.fill(old); await input.press('Enter'); await hold.started.promise;
        await input.press('Enter');
        await input.fill('最新'); await Promise.all([page.waitForResponse(res=>new URLSearchParams(res.request().postData()).get('cname')==='最新'), input.press('Enter')]);
        await text('最新结果1').waitFor();
        const response = page.waitForEvent('requestfinished', {predicate:r=>new URLSearchParams(r.postData()).get('cname') === old});
        hold.release.resolve(); await response; await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));
        assert.equal(await text('最新结果1').count(),1);
        assert.equal(await page.getByRole('alert').count(),0);
        assert.equal(seen.filter(x => x.query === old).length,1);
      }
      await input.fill('网络失败'); await input.press('Enter');
      await page.getByRole('alert').filter({hasText:'下方保留上一次查询的结果'}).waitFor();
      assert.equal(await text('最新结果1').count(),1);
      await input.fill('空条件'); await input.press('Enter');
      await page.getByText('没有符合条件的开课记录').waitFor();
      assert.equal(await text('最新结果1').count(),0);
      await input.fill('网络失败'); await input.press('Enter');
      await page.getByRole('alert').filter({hasText:'503'}).waitFor();
      assert.equal(await page.getByText('没有符合条件的开课记录').count(),0);
      await input.fill('恢复'); await input.press('Enter'); await text('恢复结果1').waitFor();
      assert.deepEqual(seen.at(-1),{query:'恢复',page:1,depId:'2'});
      assert.equal(await page.getByRole('alert').count(),0);
      assert.deepEqual(unexpectedWrites,[]); assert.deepEqual(errors,[]);
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),true);
    } finally {await browser.close();}
  });
}
