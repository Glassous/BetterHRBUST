/** Offline, synthetic-user check through the production Settings screen. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const origin = 'https://settings-fixture.invalid', dist = path.join(__dirname, '../dist');
const mime = {'.html':'text/html','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.webp':'image/webp'};
(async () => {
  const executablePath = process.env.PLAYWRIGHT_EXECUTABLE_PATH;
  const browser = await chromium.launch({ ...(executablePath ? {executablePath} : {}),
    headless:true, args:['--no-proxy-server','--host-resolver-rules=MAP * ~NOTFOUND'] });
  try {
    const context = await browser.newContext({viewport:{width:1280,height:800}, serviceWorkers:'block',
      reducedMotion:'reduce', timezoneId:'Asia/Shanghai'});
    const errors=[], unexpected=[];
    await context.addInitScript(() => {
      localStorage.setItem('better_hrbust_has_session','true');
      localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:'2026-12-30'}));
    });
    await context.route('**/*', route => {
      const url=new URL(route.request().url());
      if (url.origin!==origin) { unexpected.push(url.origin);return route.abort(); }
      const f=path.join(dist, url.pathname === '/settings' ? 'index.html' : url.pathname);
      if (!fs.existsSync(f))return route.fulfill({status:404,body:'test fixture'});
      return route.fulfill({status:200,contentType:mime[path.extname(f)]||'application/octet-stream',body:fs.readFileSync(f)});
    });
    const page = await context.newPage(); page.on('pageerror', e=>errors.push(e.message));
    await page.clock.setFixedTime(new Date('2026-12-30T09:00:00+08:00'));
    const shots=process.env.SETTINGS_SCREENSHOT_DIR;if(shots)fs.mkdirSync(shots,{recursive:true});
    for (const [width, mode] of [[1280,'light'],[320,'dark']]) {
      await page.setViewportSize({width,height:800}); await page.emulateMedia({ colorScheme:mode });
      await page.goto(origin+'/settings');
      const nav=page.getByRole('navigation',{name:'设置分区'}); await nav.waitFor();
      const jump=nav.getByRole('button',{name:'AI 与 API',exact:true}), ai=page.getByRole('region',{name:'AI 与 API',exact:true});
      const start=await jump.boundingBox();
      assert.ok(start && start.y>=0 && start.y+start.height<800 && start.x+start.width<=width,'first-screen reachable');
      assert.equal(await nav.getByRole('button').count(),4);
      if(shots)await page.screenshot({path:path.join(shots,mode+'-settings-index.png')});
      for (const label of ['教务连接','外观与主题','关于与许可','AI 与 API']) {
        const link=nav.getByRole('button',{name:label,exact:true});
        await link.focus(); await page.keyboard.press('Enter');
        const target=page.getByRole('region',{name:label,exact:true});
        assert.equal(await target.evaluate(el=>el===document.activeElement),true,label);
        assert.equal(page.url(),origin+'/settings');
      }
      assert.ok(await ai.evaluate(el=>el.getBoundingClientRect().top>=0 && el.getBoundingClientRect().top<250));
      await ai.getByRole('heading',{name:'AI 与 API',exact:true}).waitFor();
      const enabled=ai.getByRole('switch',{name:'AI 对话',exact:true});
      const consent=ai.getByRole('switch',{name:'允许数据出网'});
      assert.equal(await enabled.isChecked(),false); assert.equal(await consent.isChecked(),false);
      await enabled.click(); await ai.getByRole('button',{name:'取消',exact:true}).click();
      assert.equal(await enabled.isChecked(),false); assert.equal(await consent.isChecked(),false);
      const key=ai.getByLabel('API Key',{exact:true}); assert.equal(await key.getAttribute('type'),'password');
      if(shots)await page.screenshot({path:path.join(shots,mode+'-settings-ai.png')});
      await key.fill('OFFLINE-TEST-KEY'); await ai.getByRole('button',{name:'保存',exact:true}).click();
      await ai.getByRole('button',{name:'清除 API Key'}).waitFor(); assert.equal(await key.inputValue(),'');
      assert.equal(await key.getAttribute('placeholder'),'已设置（已隐藏）');
      await ai.getByRole('button',{name:'清除 API Key'}).click();
      await page.waitForFunction(()=>!JSON.parse(localStorage.getItem('better_hrbust_ai_config')||'{}').api_key);
      assert.equal(await ai.getByLabel('API Key',{exact:true}).getAttribute('placeholder'),'未设置');
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
      console.log('PASS',mode,width,'first-screen navigation, keyboard focus, original URL, API opt-in/cancel, local save/mask/clear');
    }
    assert.deepEqual(unexpected,[]);assert.deepEqual(errors,[]);
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
