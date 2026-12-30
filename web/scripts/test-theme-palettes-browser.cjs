/** Test the real production Web palette picker against an entirely local fixture. */
const assert = require('node:assert/strict');
const {readFileSync, existsSync, mkdirSync} = require('node:fs');
const path = require('node:path');
const {chromium} = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const dist=path.resolve(__dirname,'../dist'), origin='https://bth-fixture.invalid';
const types={'.html':'text/html','.js':'text/javascript','.css':'text/css','.png':'image/png','.webp':'image/webp','.svg':'image/svg+xml'};
const key='better_hrbust_theme_palette';
const palettes=[['default','理工靛蓝'],['forest','松林青'],['rose','暮霞玫'],['sand','暖砂金'],['graphite','石墨灰']];
(async()=>{
 const executablePath=process.env.PLAYWRIGHT_EXECUTABLE_PATH;
 const browser=await chromium.launch({...executablePath?{executablePath}:{channel:process.env.PLAYWRIGHT_CHANNEL||'msedge'},headless:true,args:['--no-proxy-server','--host-resolver-rules=MAP * ~NOTFOUND']});
 try{
  const context=await browser.newContext({viewport:{width:1440,height:1024},timezoneId:'Asia/Shanghai',serviceWorkers:'block',reducedMotion:'reduce'});
  const errors=[],unexpected=[];
  await context.addInitScript(()=>{
   localStorage.setItem('better_hrbust_has_session','true');
   localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:'2026-12-30'}));
   localStorage.setItem('better_hrbust_cache_exams',JSON.stringify([
    {courseId:'F-1',courseName:'样例 · 临近考试',time:'2026-12-31 10:00--11:30',location:'虚构教学楼 A01',property:'正常考试'},
    {courseId:'F-2',courseName:'样例 · 后续考试',time:'2027-01-09 10:00--11:30',location:'虚构教学楼 B02',property:'正常考试'}
   ]));
   localStorage.setItem('better_hrbust_cached_profile',JSON.stringify({studentNumber:'fixture',internalId:'101',realName:'演示用户'}));
  });
  await context.route('**/*',async route=>{
   const url=new URL(route.request().url());
   if(url.origin!==origin){unexpected.push(url.origin);return route.abort();}
   const file=path.join(dist,['/settings','/exam','/'].includes(url.pathname)?'/index.html':url.pathname);
   if(!existsSync(file))return route.fulfill({status:404,body:'offline fixture'});
   return route.fulfill({status:200,contentType:types[path.extname(file)]||'application/octet-stream',body:readFileSync(file)});
  });
  const page=await context.newPage();page.setDefaultTimeout(8000);page.on('pageerror',e=>errors.push(e.message));
  await page.clock.setFixedTime(new Date('2026-12-30T09:00:00+08:00'));
  await page.goto(origin+'/settings');
  const field=page.getByRole('group',{name:'主题配色'});
  await field.waitFor();
  const getVar=name=>page.evaluate(name=>getComputedStyle(document.documentElement).getPropertyValue('--md-sys-color-'+name).trim(),name);
  assert.equal(await getVar('primary'),'#4355b9','默认靛蓝值不得变化');
  assert.equal(await page.locator('html').getAttribute('data-bth-palette'),null);
  const screenshotDir=process.env.PALETTE_SCREENSHOT_DIR;
  if(screenshotDir)mkdirSync(screenshotDir,{recursive:true});
  const colors=new Set(), canvases={light:new Set(),dark:new Set()};
  const actualSurfaces=()=>page.evaluate(()=>{
    const shell=document.querySelector('#app > div'), sidebar=document.querySelector('aside');
    const heading=document.querySelector('main h3');
    if(!shell || !sidebar || !heading) throw new Error('缺少真实页面背景、侧栏或卡片');
    const card=heading.closest('[class*="overflow-hidden"]');
    const rgb=el=>getComputedStyle(el).backgroundColor;
    return [rgb(shell),rgb(sidebar),rgb(card)];
  });
  for(const [mode,label] of [['light','浅色'],['dark','深色']]){
   await page.getByRole('button',{name:label,exact:true}).click();
   await page.waitForFunction(dark=>document.documentElement.classList.contains('dark')===dark,mode==='dark');
   for(const [id,name] of palettes){
    const radio=field.getByRole('radio',{name:new RegExp(name)});
    await radio.locator('..').click();
    assert.equal(await radio.isChecked(),true);
    assert.equal(await page.locator('html').getAttribute('data-bth-palette'),id==='default'?null:id);
    const palette=await page.evaluate(()=>{
      const css=getComputedStyle(document.documentElement);
      const get=role=>css.getPropertyValue('--md-sys-color-'+role).trim();
      const rgb=value=>{let hex=value.replace(/^#/,''); if(hex.length===3)hex=hex.split('').map(c=>c+c).join(''); return [0,2,4].map(i=>parseInt(hex.slice(i,i+2),16)/255);};
      const lum=hex=>rgb(hex).map(x=>x<=.04045?x/12.92:((x+.055)/1.055)**2.4).reduce((n,x,i)=>n+x*[.2126,.7152,.0722][i],0);
      const ratio=(a,b)=>{const x=lum(a),y=lum(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);};
      const pairs=['primary','secondary','tertiary','primary-container','secondary-container','tertiary-container','surface','error-container'];
      const measured=pairs.map(role=>[role,ratio(get(role),get('on-'+role))]);
      const muted=css.getPropertyValue('--app-color-on-surface-muted').trim();
      return {primary:get('primary'),surface:get('surface'),lowest:Math.min(...measured.map(x=>x[1])),muted:ratio(muted,get('surface-container-high'))};
    });
    assert.ok(palette.lowest>=4.5,JSON.stringify({id,mode,palette}));
    if(id!=='default')assert.ok(palette.muted>=4.5,JSON.stringify({id,mode,palette}));
    colors.add(palette.primary);
    await page.waitForTimeout(330); // Existing product colour transition (300ms).
    const surfaces=await actualSurfaces();canvases[mode].add(surfaces[0]);
    assert.equal(new Set(surfaces).size,3,'页面、侧栏与卡片必须分层：'+surfaces);
    if(id==='graphite')for(const value of surfaces){
      const [r,g,b]=value.match(/\d+/g).map(Number);assert.ok(r===g&&g===b,'石墨灰不应偏蓝：'+value);
    }
    assert.equal(await page.evaluate(k=>localStorage.getItem(k),key),id==='default'?null:id);
    console.log(JSON.stringify({id,mode,...palette,surfaces}));
    if(screenshotDir){
     await field.scrollIntoViewIfNeeded();
     await page.screenshot({path:path.join(screenshotDir,`${mode}-${id}.png`)});
    }
   }
   // Verify a real business page outside Settings, independently of the overview scenery.
   await page.goto(origin+'/exam');
   await page.getByRole('heading',{name:'临近考试倒计时雷达'}).waitFor();
   await page.getByRole('heading',{name:'样例 · 临近考试'}).waitFor();
   await page.getByRole('heading',{name:'样例 · 后续考试'}).waitFor();
   const danger=await page.evaluate(()=>getComputedStyle(document.documentElement).getPropertyValue('--md-sys-color-error-container').trim());
   assert.equal(danger,mode==='dark'?'#93000a':'#ffdad6','语义警示仍保留原色');
   const surfaces=await actualSurfaces();assert.equal(new Set(surfaces).size,3);
   for(const value of surfaces){const [r,g,b]=value.match(/\d+/g).map(Number);assert.ok(r===g&&g===b,'考试页未继承石墨灰：'+value);}
   if(screenshotDir)await page.screenshot({path:path.join(screenshotDir,`${mode}-graphite-exam.png`)});
   console.log('exam',mode,surfaces);
   await page.goto(origin+'/settings'); await field.waitFor();
  }
  for(const mode of ['light','dark']) assert.equal(canvases[mode].size,5,mode+'五种配色不能只改按钮');
  assert.equal(colors.size,10,'各亮暗配色都必须真正改变主题色');
  await page.reload();
  await field.waitFor();
  assert.equal(await field.getByRole('radio',{name:'石墨灰'}).isChecked(),true,'重载后保留本机配色');
  const chosen=field.getByRole('radio',{name:'石墨灰'});
  await chosen.focus();await page.keyboard.press('ArrowLeft');
  assert.equal(await field.getByRole('radio',{name:'暖砂金'}).isChecked(),true,'原生键盘单选切换');
  for(const width of [390,320]){
   await page.setViewportSize({width,height:844});
   await field.scrollIntoViewIfNeeded();
   assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
   if(screenshotDir)await page.screenshot({path:path.join(screenshotDir,`mobile-${width}.png`)});
  }
  await page.evaluate(k=>localStorage.setItem(k,'invalid-value'),key);
  await page.reload();await field.waitFor();
  assert.equal(await page.locator('html').getAttribute('data-bth-palette'),null,'未知旧数据回退默认');
  await page.evaluate(k=>{const original=Storage.prototype.setItem;Storage.prototype.setItem=function(name,value){if(name===k)throw new Error('quota fixture');return original.call(this,name,value);};},key);
  await field.getByText('松林青',{exact:true}).click();
  await field.getByRole('status').filter({hasText:'未能保存'}).waitFor();
  assert.equal(await page.locator('html').getAttribute('data-bth-palette'),'forest','持久化失败时当前页面仍可预览');
  assert.deepEqual(errors,[]);assert.deepEqual(unexpected,[]);
  console.log('PASS the real offline palette picker, default preservation, keyboard, persistence, error and narrow-width cases');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
