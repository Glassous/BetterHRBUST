// npm run build && PLAYWRIGHT_MODULE_PATH=... CHROMIUM_PATH=... node scripts/test-course-resources-browser.cjs
// All documents and course records are local fixtures; the external tab never reaches the network.
const assert = require('node:assert/strict');
const { test } = require('node:test');
const fs = require('node:fs/promises');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const bth = 'https://bth.test';
const hub = 'https://hrbustnekohub.vodyanitsa.top';
const dist = path.resolve(__dirname, '../dist');
const mime = { '.html': 'text/html', '.js': 'application/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.png': 'image/png', '.svg': 'image/svg+xml' };

test('course card → real dialog → public course + tag, and school directory', async () => {
  const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || undefined });
  try {
    for (const width of [390, 1280]) {
      const ctx = await browser.newContext({ viewport: { width, height: 844 }, serviceWorkers: 'block' });
      const requests = [], pageErrors = [];
      const courseName = 'C++ & C#（双语）';
      await ctx.addInitScript(({ origin, courseName }) => {
        if(location.origin !== origin) return;
        localStorage.setItem('better_hrbust_has_session','true');
        localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate: new Date().toLocaleDateString('en-CA')}));
        localStorage.setItem('better_hrbust_cache_current_courses', JSON.stringify([
          { courseId:'CUR-123', courseName, teacher:'Fixture-only' }, { courseId:'NO-NAME', courseName:'' },
        ]));
        localStorage.setItem('better_hrbust_cache_scores',JSON.stringify([{courseId:'OLD-123',courseName}]));
      }, { origin: bth, courseName });
      await ctx.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (url.origin === hub) {
          requests.push(route.request());
          return route.fulfill({ contentType:'text/html', body:'Public catalog fixture' });
        }
        if (url.origin !== bth) return route.abort();
        const file = /^\/(course|resources|)$/.test(url.pathname) ? 'index.html' : url.pathname.slice(1);
        try { return await route.fulfill({ body:await fs.readFile(path.join(dist, file)), contentType:mime[path.extname(file)] || 'application/octet-stream' }); }
        catch { return route.fulfill({ status:404, body:'fixture not found' }); }
      });
      const page = await ctx.newPage();
      page.setDefaultTimeout(6000);
      page.on('pageerror', error => pageErrors.push(error.message));
      await page.goto(bth + '/course');
      const buttons = page.getByRole('button', {name:'查资料：'+courseName, exact:true});
      await buttons.first().click();
      const dialog = page.getByRole('dialog', {name:'课程资料'});
      await dialog.getByText('教务课程编号：CUR-123', {exact:true}).waitFor();
      await dialog.getByText(/有同名的不同课程/).waitFor();
      await dialog.getByText(/没有匹配完整课名或编号/).waitFor();
      assert.equal(await dialog.getByRole('link').count(), 4);
      const rects = await dialog.getByRole('link').evaluateAll(links =>
        links.map(link => [link.offsetTop, link.offsetWidth, link.offsetHeight]));
      assert.ok(rects.every(([,w,h]) => w >= 44 && h >= 44));
      assert.equal(new Set(rects.map(([top]) => top)).size, width === 390 ? 2 : 1);
      assert.equal(requests.length,0, 'opening a course must not contact the community');
      const exam = dialog.getByRole('link', {name:'历年真题'});
      const popupReady = page.waitForEvent('popup');
      await exam.click();
      const popup = await popupReady;
      await popup.waitForLoadState();
      assert.equal(new URL(popup.url()).hash, '#/?' + new URLSearchParams({course:courseName,tag:'历年真题'}));
      assert.deepEqual(await popup.evaluate(() => [document.referrer, Boolean(window.opener)]), ['',false]);
      assert.equal(requests.length,1);
      await popup.close();
      await page.keyboard.press('Escape');
      await dialog.waitFor({state:'hidden'});
      await buttons.last().click();
      await dialog.getByText('教务课程编号：OLD-123', {exact:true}).waitFor();
      await dialog.getByRole('button',{name:'浏览教务处全部资料'}).click();
      await page.getByRole('textbox',{name:'搜索资料'}).waitFor();
      await page.goBack();
      await page.getByRole('button',{name:'查资料：NO-NAME',exact:true}).click();
      await dialog.getByText(/缺少课名/).waitFor();
      assert.equal(await dialog.getByRole('link').count(), 0);
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
      assert.deepEqual(pageErrors,[]);
      await ctx.close();
    }
  } finally { await browser.close(); }
});
