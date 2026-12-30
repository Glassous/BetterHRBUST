/** Offline production-app verification with isolated synthetic fixture storage. */
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const {chromium}=require(process.env.PLAYWRIGHT_MODULE_PATH||'playwright');
const origin='https://mascot-fixture.invalid',dist=path.join(__dirname,'../dist');
const types={'.html':'text/html','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.webp':'image/webp'};
const key='better_hrbust_mascot_hints_v1',initial=new Date('2026-12-30T09:00:00+08:00').getTime();
const shots=process.env.MASCOT_SCREENSHOT_DIR;if(shots)fs.mkdirSync(shots,{recursive:true});
(async()=>{
 const browser=await chromium.launch({...(process.env.PLAYWRIGHT_EXECUTABLE_PATH?{executablePath:process.env.PLAYWRIGHT_EXECUTABLE_PATH}:{}),headless:true,args:['--no-proxy-server','--host-resolver-rules=MAP * ~NOTFOUND']});
 const errors=[],external=[],apiCalls=[];
 async function fixture({width=1440,height=1000,mode='light',state=null,ready=false,hasTimetable=true,missingKey=false,examRows=[],fail=false,expired=false,tab='dashboard',motion='reduce'}={}){
  const context=await browser.newContext({viewport:{width,height},colorScheme:mode,reducedMotion:motion,timezoneId:'Asia/Shanghai',serviceWorkers:'block'});
  await context.addInitScript(({state,ready,hasTimetable,missingKey,fail,expired,key,examRows,initial})=>{
   localStorage.setItem('better_hrbust_has_session','true');
   localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:'2026-12-30',lastSyncAt:initial}));
   localStorage.setItem('better_hrbust_cached_profile',JSON.stringify({studentNumber:'fixture',internalId:'101',realName:'演示用户'}));
   localStorage.setItem('better_hrbust_cache_exams',JSON.stringify(examRows));
   if(hasTimetable)localStorage.setItem('better_hrbust_cache_timetable',JSON.stringify({cells:[{courseName:'虚构课程',day:5,sectionIndex:1,sectionLabel:'第一大节',weeks:'1-20'}],unarranged:[]}));
   if(expired)localStorage.setItem('better_hrbust_session_expired','true');
   if(ready||missingKey)localStorage.setItem('better_hrbust_ai_config',JSON.stringify({enabled:true,consent:true,base_url:'https://ai-fixture.invalid/v1',model:'fake-model',...(ready?{api_key:'NOT-A-REAL-KEY'}:{})}));
   if(state!==null&&!localStorage.getItem(key))localStorage.setItem(key,JSON.stringify(state));
   if(fail){const old=Storage.prototype.setItem;Storage.prototype.setItem=function(k,v){if(k===key)throw Error('fixture quota');return old.call(this,k,v);};}
  },{state,ready,hasTimetable,missingKey,fail,expired,key,examRows,initial});
  await context.route('**/*',route=>{
   const url=new URL(route.request().url()); if(url.origin!==origin){external.push(url.origin);return route.abort();}
   const file=path.join(dist,['/','/dashboard','/timetable','/settings','/login','/exam'].includes(url.pathname)?'/index.html':url.pathname);
   if(!fs.existsSync(file)){apiCalls.push(url.pathname);return route.fulfill({status:404,body:'fixture'});}
   return route.fulfill({status:200,contentType:types[path.extname(file)]||'application/octet-stream',body:fs.readFileSync(file)});
  });
  const page=await context.newPage(); page.on('pageerror',e=>errors.push(e.message));
  await page.clock.install({time:new Date(initial)});
  await page.goto(origin+'/'+tab);await page.waitForLoadState('load');
  const hint=page.getByRole('region',{name:'理工娘小提示'});
  return {context,page,hint};
 }
 async function idle(page){await page.clock.fastForward(12_000); await page.waitForTimeout(150);}
 async function snap(page,name){if(shots)await page.screenshot({path:path.join(shots,name+'.png')});}
 async function assertTail(page) {
   await page.waitForFunction(()=>{
    const bubble=document.querySelector('.mascot-speech-layout'),tail=bubble?.querySelector('svg.mascot-speech__tail');
    const anchor=[...document.querySelectorAll('[data-bth-mascot-trigger]')].find(el=>el.getBoundingClientRect().width>0&&el.getBoundingClientRect().height>0);
    if(!bubble||!tail||!anchor)return false;
    const t=tail.getBoundingClientRect(),a=anchor.getBoundingClientRect(),mobile=bubble.classList.contains('mascot-speech--mobile');
    const tipX=t.left+t.width*(mobile?16:12)/28,tipY=mobile?t.top:t.bottom;
    return Math.abs(tipX-(a.left+a.width/2))<=4 && Math.abs(tipY-(mobile?a.bottom:a.top))<=14;
   });
 }
 try{
  for(const [width,mode] of [[390,'dark'],[1280,'light']]){
   const {context,page,hint}=await fixture({width,mode,examRows:[{courseId:'Q',courseName:'演示课程',time:'2026-12-30 15:30--17:10',location:'待定'}]});
   await idle(page);await hint.waitFor();await assertTail(page);assert.match(await hint.innerText(),/没写考场/);
   await hint.getByRole('button',{name:'看考试日程'}).click();
   await page.getByRole('region',{name:'考试日程表'}).getByText('演示课程',{exact:true}).waitFor();
   await hint.waitFor({state:"detached"});await context.close();
  }
  for(const [width,mode] of [[390,'dark'],[1280,'light']]){
    const nowRows=[{courseId:'A',courseName:'操作系统',time:'2026-12-30 17:00--18:30',location:'待定'},
                    {courseId:'B',courseName:'数据库',time:'2026-12-30 17:30--19:00',location:'A301'}];
    const {context,page,hint}=await fixture({width,mode,examRows:nowRows});
    await idle(page);await hint.waitFor();await assertTail(page);
    assert.match(await hint.innerText(),/操作系统、数据库：12月30日 17:30–18:30 重叠/);
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    await hint.getByRole('button',{name:'核对考试日程'}).click();
    const table=page.getByRole('region',{name:'考试日程表'});
    await table.getByText('操作系统',{exact:true}).waitFor();await table.getByText('数据库',{exact:true}).waitFor();
    await page.getByText(/请核对两门课的考试安排/).waitFor();
    await hint.waitFor({state:'detached'});await context.close();
  }
  // Existing real UI on desktop, no obstruction, keyboard close and persisted dedup.
  {
   const {context,page,hint}=await fixture();
   assert.equal(await hint.count(),0,'not immediate');
   await idle(page);await hint.waitFor();await assertTail(page);
   assert.equal(await hint.count(),1);
   await snap(page,'desktop-light');
   const [bb,main]=await Promise.all([hint.boundingBox(),page.locator('main').boundingBox()]);assert.ok(bb.x+bb.width<=main.x,'desktop hint must not overlap content');
   const old=await page.evaluate(k=>JSON.parse(localStorage.getItem(k)),key);assert.deepEqual(old.seen,['appearance-v1']);
   await hint.getByRole('button',{name:'关闭本条提示'}).focus();await page.keyboard.press('Escape');await hint.waitFor({state:'detached'});
   assert.equal(await page.locator(':focus').getAttribute('aria-label'),'打开 AI 对话');
   await page.reload();await idle(page);assert.equal(await hint.count(),0,'seen hint persists');
   await context.close();
  }
  // Mobile flow, real settings navigation, feature opt-out persisted.
  {
   const {context,page,hint}=await fixture({width:320,height:844,mode:'dark'});
   await idle(page);await hint.waitFor();await assertTail(page);await snap(page,'mobile-dark');
   const bb=await hint.boundingBox(), main=await page.locator('main').boundingBox();assert.ok(bb.y+bb.height<=main.y && bb.x>=0 && bb.x+bb.width<=320);
   await page.setViewportSize({width:390,height:844});await assertTail(page);await snap(page,'mobile-390-dark');
   await hint.getByRole('button',{name:'去设置'}).click();await page.waitForURL('**/settings');
   const preference=page.getByRole('switch',{name:'偶尔显示功能提示'});
   await preference.click();assert.equal(await preference.isChecked(),false);await snap(page,'settings-disabled');
   await page.reload();await preference.waitFor();assert.equal(await preference.isChecked(),false);
   await context.close();
  }
  // Existing AI entry is used only when configured and timetable exists. Opening it sends nothing.
  {
   const {context,page,hint}=await fixture({tab:'timetable',ready:true,mode:'dark',state:{enabled:true,seen:['appearance-v1'],lastShownAt:initial-86400000-1}});
   await idle(page);await hint.waitFor();assert.match(await hint.innerText(),/配置好后可生成调课方案，确认才生效/);
   await snap(page,'desktop-dark-ai');await hint.getByRole('button',{name:'打开 AI'}).click();
   await page.locator('[aria-label="AI 对话"]').waitFor();await hint.waitFor({state:'detached'});
   await page.keyboard.press('Escape');await idle(page);assert.equal(await hint.count(),0);
   await context.close();
  }
  // Feature discovery is most useful before configuration. Open the real setup
  // guide with no settings at all, or a configured endpoint/model but missing Key.
  for (const missingKey of [false,true]) {
   const {context,page,hint}=await fixture({tab:'timetable',missingKey,mode:'dark'});
   await idle(page);await hint.waitFor();
   if(shots)await snap(page,missingKey?'mobile-or-desktop-missing-key-hint':'unconfigured-ai-hint');
   await hint.getByRole('button',{name:'打开 AI'}).click();
   await page.getByText('三步启用教务 AI 助手',{exact:true}).waitFor();
   if(missingKey)await page.getByText(/缺少 API Key/).waitFor();
   if(shots)await snap(page,missingKey?'missing-key-real-drawer':'unconfigured-real-drawer');
   await page.getByRole('button',{name:'前往设置',exact:true}).click();await page.waitForURL('**/settings');
   const apiKey=page.getByLabel('API Key',{exact:true});await apiKey.waitFor();
   assert.equal(await apiKey.getAttribute('type'),'password');
   assert.equal(await apiKey.inputValue(),'');
   await hint.waitFor({state:'detached'});
   await context.close();
  }
  for(const options of [{tab:'timetable',hasTimetable:false},{tab:'login'},{state:{enabled:false}},{height:500},{fail:true},{expired:true},{tab:'timetable',ready:true,state:{enabled:true,seen:['appearance-v1'],lastShownAt:initial-1000}}]){
   const {context,page,hint}=await fixture(options);await idle(page);assert.equal(await hint.count(),0,JSON.stringify(options));await context.close();
  }
  // Actual dashboard cover editor and layout menu must also suppress these tips.
  {
   const {context,page,hint}=await fixture();
   await page.getByRole('button',{name:'更多选项',exact:true}).click();
   await page.getByRole('menuitem',{name:'调整封面'}).click();
   await page.getByRole('dialog',{name:'调整封面'}).waitFor();
   await idle(page);assert.equal(await hint.count(),0,'real cover editor blocks');
   await context.close();
  }
  // Existing native/custom overlay semantics suppress both pending and already-visible hints.
  {
   const {context,page,hint}=await fixture();
   await page.evaluate(()=>{const d=document.createElement('dialog');d.id='fixture-dialog';d.textContent='测试系统弹窗';document.body.append(d);d.showModal();});
   await idle(page);assert.equal(await hint.count(),0,'dialog blocks');
   await page.evaluate(()=>document.querySelector('#fixture-dialog').close());
   await idle(page);await hint.waitFor();
   await page.evaluate(()=>document.querySelector('#fixture-dialog').showModal());await hint.waitFor({state:'detached'});
   await context.close();
  }

  // Inspect the real CSS transitions in Chromium and export frames at actual transition times.
  if(process.env.MASCOT_MOTION_SCREENSHOT_DIR){
   const out=process.env.MASCOT_MOTION_SCREENSHOT_DIR;fs.mkdirSync(out,{recursive:true});
   for(const [width,height,name] of [[1440,1000,'desktop'],[320,844,'mobile']]){
    const {context,page,hint}=await fixture({width,height,motion:'no-preference'});
    await page.evaluate(()=>{
     const observer=new MutationObserver(()=>{
      const bubble=document.querySelector('.mascot-speech-layout');
      const transitions=bubble?.getAnimations({subtree:true})||[];
      if(transitions.some(anim=>anim.transitionProperty==='transform')){
       window.__speechTransitions=transitions;
       for(const animation of transitions){animation.pause();animation.currentTime=0;}
       observer.disconnect();
      }
     });
     observer.observe(document.body,{subtree:true,childList:true,attributes:true,attributeFilter:['class']});
    });
    await page.clock.fastForward(12_000);
    await page.waitForFunction(()=>window.__speechTransitions?.length>0);
    const clip=width===320?{x:0,y:0,width:320,height:200}:{x:0,y:Math.max(0,height-230),width:288,height:230};
    const motionChecks=[];
    for(const ms of [0,55,110,180,250]){
     await page.evaluate(ms=>{for(const animation of window.__speechTransitions)animation.currentTime=ms;},ms);
     const pose=await hint.evaluate(el=>{
       const inner=el.querySelector('.mascot-speech'),css=getComputedStyle(inner);
       return {opacity:Number(getComputedStyle(el).opacity),transform:css.transform,origin:css.transformOrigin,tail:getComputedStyle(el).getPropertyValue('--tail-x').trim()};
     });
     motionChecks.push(pose);
     await page.screenshot({path:path.join(out,name+'-'+ms+'.png'),clip});
    }
    assert.ok(motionChecks[0].opacity<motionChecks[4].opacity,'speech grows in from mascot');
    assert.notEqual(motionChecks[0].transform,motionChecks[4].transform);
    const [originX]=motionChecks[4].origin.split(' ').map(parseFloat);
    assert.ok(Math.abs(originX-parseFloat(motionChecks[4].tail))<1,'transform originates at measured tail');
    console.log('MOTION',name,JSON.stringify(motionChecks));
    await context.close();
   }
  }
  // No AI, campus, or other origins contacted by any hint case (native Login may
  // request same-origin fixture CAPTCHA; its requests are rejected by the stub).
  assert.deepEqual(external,[]);assert.deepEqual(errors,[]);
  assert.equal(apiCalls.filter(p=>p.includes('chat/completions')).length,0);
  console.log('PASS: desktop/mobile, keyboard, actual routes, configured/unconfigured/missing-key AI discovery and real setup, cache, rate limit, disabled, reload, dialog/auth, failed storage; no external origin or chat request');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
