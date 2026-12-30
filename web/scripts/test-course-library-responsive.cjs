// npm run build, then node --test scripts/test-course-library-responsive.cjs
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const {test} = require('node:test');
const {chromium} = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const dist = path.resolve(process.env.COURSE_TEST_DIST || path.join(__dirname,'../dist'));
const site = 'https://course.fixture.test';
const longName = '计算机图形学与虚拟现实程序设计（双语）';
const html = '<table><tr><th>课程号</th><th>课程名</th><th>学分</th><th>总学时</th><th>院系</th><th>考核方式</th></tr>'
  + '<tr><td>CS101</td><td>'+longName+'</td><td>3.5</td><td>56</td><td>计算机科学与技术学院（软件与大数据方向）</td><td>考试</td></tr>'
  + '<tr><td>CS102</td><td>系统实践</td><td>1</td><td>16</td><td>计算机学院</td><td>考查</td></tr></table>';
const mime = {'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml'};

test('course library: compact list and wide table open the same accessible details', async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM_PATH || undefined});
  try {
    for (const width of [320,390,900,1440]) {
      const ctx = await browser.newContext({viewport:{width,height:900},serviceWorkers:'block',reducedMotion:'reduce',colorScheme:width===320 || width===1440?'dark':'light'});
      await ctx.addInitScript(() => {
        localStorage.setItem('better_hrbust_has_session','true');
        localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:new Date().toLocaleDateString('en-CA')}));
      });
      let reads = 0;
      await ctx.route('**/*',async route => {
        const url = new URL(route.request().url());
        if (url.origin!==site) return route.abort();
        if (url.pathname.endsWith('/course_list.jsdo') && route.request().method()==='POST') {
          reads++;
          return route.fulfill({contentType:'text/html; charset=utf-8',body:route.request().postData()?.includes('keyvalue=EMPTY') ? '<table><tr><th>课程号</th><th>课程名</th></tr></table>' : html});
        }
        const relative = url.pathname==='/course-search' ? 'index.html' : url.pathname.slice(1);
        try {
          return await route.fulfill({body:await fs.readFile(path.join(dist,relative)),contentType:mime[path.extname(relative)] || 'application/octet-stream'});
        } catch { return route.fulfill({status:404,body:'Fixture'}); }
      });

      const page = await ctx.newPage();
      page.setDefaultTimeout(4000);
      const errors=[];
      page.on('pageerror', e=>errors.push(e.message));
      await page.goto(site+'/course-search');
      await page.getByRole('textbox',{name:'课程关键词'}).fill('CS');
      await page.getByRole('button',{name:'查询',exact:true}).click();
      await page.getByText('共 2 门课程').waitFor();
      const button = page.getByRole('button',{name:'查看课程详情：'+longName,exact:true});
      assert.equal(await button.count(),1,'hidden alternate layout must not add another tab stop');
      const tableVisible=await page.getByRole('table').count()>0;
      if(width===1440) assert.equal(tableVisible,true);
      if(width<=390) assert.equal(tableVisible,false);
      const available= await button.evaluate(el=>el.closest('.catalog-results').clientWidth);
      assert.equal(tableVisible,available>=704);
      assert.equal(await button.evaluate(el=>el.closest('.catalog-results').scrollWidth<=el.closest('.catalog-results').clientWidth),true);
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
      if (process.env.COURSE_AUDIT_DIR) await page.screenshot({path:path.join(process.env.COURSE_AUDIT_DIR,'library-'+width+'.png')});
      for(let i=0; i<8 && !(await button.evaluate(el=>el===document.activeElement)); i++) await page.keyboard.press('Tab');
      assert.equal(await button.evaluate(el=>el===document.activeElement),true,'result must be reachable with Tab');
      await page.keyboard.press('Enter');
      const dialog=page.getByRole('dialog',{name:'课程信息'});
      await dialog.getByText(longName,{exact:true}).waitFor();
      await dialog.getByText('CS101',{exact:true}).waitFor();
      await page.keyboard.press('Escape');
      await dialog.waitFor({state:'hidden'});
      assert.equal(await button.evaluate(el=>el===document.activeElement),true);
      assert.equal(reads,1);
      await page.getByRole('textbox',{name:'课程关键词'}).fill('EMPTY');
      await page.getByRole('button',{name:'查询',exact:true}).click();
      await page.getByText('没有匹配的课程，试试课程号或更短的关键词。').waitFor();
      assert.equal(await button.count(),0);
      assert.deepEqual(errors,[]);
      await ctx.close();
    }
  } finally {await browser.close();}
});
