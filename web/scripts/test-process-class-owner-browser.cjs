// Exercises the real teaching-process route and picker; only session identity is synthetic.
const {test}=require('node:test'), assert=require('node:assert/strict');
const path=require('node:path'), os=require('node:os'), fs=require('node:fs/promises');
const {chromium}=require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
test('switching accounts restores only their own confirmed class; public browsing stays available',async()=>{
  const {createServer}=await import('vite');
  const root=path.resolve(__dirname,'..');
  const cache=await fs.mkdtemp(path.join(os.tmpdir(),'process-owner-vite-'));
  const server=await createServer({root,cacheDir:cache,configFile:path.join(root,'vite.config.mjs'),
    server:{host:'127.0.0.1',port:0,hmr:false,open:false},logLevel:'error'});
  let browser;
  try{
    await server.listen();const site='http://127.0.0.1:'+server.httpServer.address().port;
    browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH || undefined});
    for(const [width,theme] of [[390,'dark'],[1280,'light']]){
      const ctx=await browser.newContext({viewport:{width,height:850},colorScheme:theme,serviceWorkers:'block',reducedMotion:'reduce'});
      try{
        const blocked=[];
        await ctx.route('**/*',async route=>{
          const url=new URL(route.request().url());
          if(url.origin!==site || /^\/(?:api|auth|atrust|jwzx|student|academic)\//.test(url.pathname)){
            blocked.push(url.origin===site?url.pathname:url.hostname);return route.fulfill({status:404,body:'No academic backend in this test'});
          }return route.continue();
        });
        await ctx.addInitScript(()=>localStorage.setItem('better_hrbust_process_class',JSON.stringify({name:'旧设备测试记录'})));
        const page=await ctx.newPage();page.setDefaultTimeout(12000);
        await page.goto(site+'/process',{waitUntil:'domcontentloaded'});
        const choose=page.getByRole('button',{name:'指定我的班级',exact:true});
        await choose.waitFor();assert.equal(await page.getByText('旧设备测试记录',{exact:true}).count(),0);
        await page.evaluate(async()=>{
          const {useSession}=await import('/src/composables/useSession.js');
          const {useTeachingProcess}=await import('/src/composables/useTeachingProcess.js');
          const s=useSession(),p=useTeachingProcess();
          window.fixture={
            enter(number,profile=number,active=true,expired=false){
              s.studentNumber.value=number;s.userProfile.studentNumber=profile;
              s.isSessionExpired.value=expired;s.isLoggedIn.value=active;
            },choice:()=>p.myClass.value?.name??null, scope:()=>p.ownerKey.value
          };
        });
        async function pick(i){
          await choose.click();
          const dlg=page.getByRole('dialog',{name:'指定我的班级'});
          const rows=dlg.locator('.picker-list button, .picker-results button, button.picker-item');
          const fallback=dlg.locator('button').filter({hasText:/学时/});
          const row=await rows.count()?rows.nth(i):fallback.nth(i);
          await row.click();await dlg.waitFor({state:'hidden'});
          const val=await page.evaluate(()=>fixture.choice());assert.ok(val);return val;
        }
        const guest=await pick(0);
        await page.evaluate(()=>fixture.enter('sample-A'));await choose.waitFor();
        assert.equal(await page.evaluate(()=>fixture.choice()),null);
        const a=await pick(1);assert.notEqual(a,guest);
        await page.evaluate(()=>fixture.enter('sample-B'));await choose.waitFor();
        assert.equal(await page.evaluate(()=>fixture.choice()),null);
        await choose.click();
        await page.evaluate(()=>fixture.enter('sample-B','sample-A'));
        await page.getByRole('dialog').waitFor({state:'hidden'});
        assert.equal(await page.evaluate(()=>fixture.scope()),null);assert.ok(await choose.isDisabled());
        await page.evaluate(()=>fixture.enter('sample-B')); const b=await pick(2);assert.notEqual(a,b);
        await page.evaluate(()=>fixture.enter('sample-A','sample-A',false,true));
        assert.equal(await page.evaluate(()=>fixture.choice()),a);
        assert.ok(await page.getByText(a,{exact:false}).first().isVisible());
        await page.evaluate(()=>fixture.enter('','',false,false));
        assert.equal(await page.evaluate(()=>fixture.choice()),guest);
        await page.evaluate(()=>fixture.enter('sample-B'));
        assert.equal(await page.evaluate(()=>fixture.choice()),b);
        assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
        // Entering a synthetic signed-in state wakes the app shell's existing profile/session checks.
        // All are fulfilled locally above. No class-choice endpoint or third-party host is allowed.
        const shellChecks=new Set(['/academic/student/currcourse/currcourse.jsdo',
          '/academic/student/studentinfo/studentInfoModifyIndex.do','/academic/showPersonalInfo.do']);
        assert.deepEqual(blocked.filter(destination=>!shellChecks.has(destination)),[]);
      }finally{await ctx.close();}
    }
  }finally{await browser?.close();await server.close();await fs.rm(cache,{recursive:true,force:true});}
});
