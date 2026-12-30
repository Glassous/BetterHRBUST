// Run after npm run build; PLAYWRIGHT_MODULE_PATH and CHROMIUM_PATH are optional.
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const { test } = require('node:test');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const origin = 'https://bth.test';
const dist = path.resolve(__dirname, '../dist');
const mime = { '.html': 'text/html', '.js': 'application/javascript', '.css': 'text/css', '.svg':'image/svg+xml' };

test('find a school attachment, open the indexed URL, and change filters', async () => {
  const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || undefined });
  try {
    const ctx = await browser.newContext({ serviceWorkers:'block', reducedMotion:'reduce', viewport:{width:390,height:844} });
    const opened = [];
    await ctx.route('**/*', async route => {
      const url = new URL(route.request().url());
      if (url.hostname === 'jwzx.hrbust.edu.cn' && url.pathname.endsWith('/downloadTheolFile.do')) {
        opened.push(url);
        return route.fulfill({ contentType:'text/html', body:'Indexed school attachment fixture' });
      }
      if (url.origin !== origin) return route.abort();
      const relative = url.pathname === '/resources' ? 'index.html' : url.pathname.slice(1);
      try {
        return await route.fulfill({ body:await fs.readFile(path.join(dist, relative)), contentType:mime[path.extname(relative)] || 'application/octet-stream' });
      } catch {
        return route.fulfill({status:404,body:'Offline fixture'});
      }
    });

    const page = await ctx.newPage();
    const errors = [];
    page.on('pageerror', e => errors.push(e.message));
    await page.goto(origin + '/resources');
    const search = page.getByRole('textbox', {name:'搜索资料'});
    const category = page.getByRole('button', {name:'资料分类',exact:true});
    await search.fill('学籍异动告知单');
    const file = page.getByRole('link',{name:'哈尔滨理工大学学籍异动告知单.doc',exact:true});
    await file.waitFor();
    for (const width of [320, 390, 1280]) {
      await page.setViewportSize({width, height:844});
      await page.waitForFunction(link => {
        const rect = link.getBoundingClientRect();
        return rect.height >= 44 && rect.left >= 0 && rect.right <= window.innerWidth;
      }, await file.elementHandle(), {timeout:3000});
      const bounds = await file.boundingBox();
      assert.ok(bounds && bounds.height >= 44 && bounds.x >= 0 && bounds.x + bounds.width <= width, 'attachment is visible and easy to tap at '+width+'px: '+JSON.stringify(bounds));
    }
    assert.equal(await page.locator('article').count(),1);
    assert.equal(opened.length,0);
    const expected = new URL(await file.getAttribute('href'));
    const popupReady = page.waitForEvent('popup');
    await file.click();
    const popup = await popupReady;
    await popup.waitForLoadState();
    assert.equal(opened.length,1);
    assert.equal(opened[0].hostname, expected.hostname);
    assert.equal(opened[0].pathname + opened[0].search, expected.pathname + expected.search);
    assert.ok(opened[0].searchParams.get('id'));
    await popup.close();

    await category.click();
    await page.getByRole('option', {name:'多媒体教室管理',exact:true}).click();
    await page.getByRole('status').filter({hasText:'未找到匹配资料'}).waitFor();
    await page.getByRole('button', {name:'搜索全部分类'}).click();
    await file.waitFor();
    assert.equal(await search.inputValue(),'学籍异动告知单');
    await search.fill('目录没有这项资料');
    await page.getByRole('button', {name:'查看全部资料'}).click();
    assert.equal(await search.inputValue(),'');
    await search.fill('封皮８ｋ');
    await page.getByRole('link', {name:'封皮8K.doc',exact:true}).waitFor();
    assert.equal(await page.getByRole('link', {name:'封皮B5.doc',exact:true}).count(),0);
    await search.fill('毕业设计封皮');
    await page.getByRole('link', {name:'封皮B5.doc',exact:true}).waitFor();
    await search.fill('');
    await page.getByRole('button', {name:'下一页'}).click();
    await search.fill('借用教室申请表');
    await page.getByRole('link', {name:'借用教室申请表',exact:true}).waitFor();
    assert.deepEqual(errors,[]);
  } finally { await browser.close(); }
});
