// npm run build && node --test scripts/test-feedback-receipt-browser.cjs
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const {test} = require('node:test');
const {chromium} = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const dist = path.resolve(process.env.BTH_FEEDBACK_DIST || path.join(__dirname,'../dist'));
const site = 'https://feedback.fixture.test';
const mime={'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml'};
const valid={code:0,data:{id:'receipt-test-1',createdAt:'2026-12-30T05:00:00Z'}};

test('feedback form and receipt agree with what was submitted and keep drafts on unconfirmed returns',async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined});
  try{
    for(const [width,theme,kind] of [[320,'light','plain'],[390,'light','plain'],[390,'dark','signed'],[1280,'light','contact'],[1280,'dark','contact']]){
      const ctx=await browser.newContext({serviceWorkers:'block',colorScheme:theme,reducedMotion:'reduce',viewport:{width,height:900},timezoneId:'Asia/Shanghai'});
      await ctx.addInitScript(()=>{localStorage.setItem('better_hrbust_has_session','true');localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:new Date().toLocaleDateString('en-CA')}));});
      await ctx.addCookies([{name:'fixtureCookie',value:'test',url:site}]);
      let hold,requests=[],reply=valid,http=200;
      await ctx.route('**/*',async route=>{
        const url=new URL(route.request().url());
        if(url.origin!==site)return route.abort();
        if(url.pathname==='/api/feedback'){
          requests.push({body:route.request().postDataJSON(),headers:await route.request().allHeaders()});
          await new Promise(resolve=>hold=resolve);
          if (!http) return route.abort('connectionreset');
          return route.fulfill({status:http,contentType:'application/json',body:JSON.stringify(reply)});
        }
        if(url.pathname.endsWith('currcourse.jsdo'))return route.fulfill({contentType:'text/html',body:'<script>var studentid="101";var year="2026";</script><select name="term"><option selected value="1">1</option></select>'});
        const relative=url.pathname==='/feedback'?'index.html':url.pathname.slice(1);
        try{return await route.fulfill({body:await fs.readFile(path.join(dist,relative)),contentType:mime[path.extname(relative)]||'application/octet-stream'});}
        catch{return route.fulfill({status:404,body:'Fixture'});}
      });
      const page=await ctx.newPage();page.setDefaultTimeout(3500);await page.goto(site+'/feedback');
      const form=page.locator('form');const text=form.locator('textarea[name="content"]');
      const contact=form.locator('input[name="contact"]');const switcher=form.getByRole('switch');
      const submit=form.getByRole('button',{name:'提交反馈',exact:true});
      const signature=kind==='signed'?'学生甲':'';
      const address=kind!=='plain'?'feedback-test@example.test':'';
      const message='切换学期后希望保留筛选。';
      await text.fill(message);if(address)await contact.fill(address);
      if(signature){await switcher.click();await form.locator('input[name="signature"]').fill(signature);}
      const posted=page.waitForRequest(r=>new URL(r.url()).pathname==='/api/feedback');
      await submit.click();await posted;await page.waitForFunction(()=>document.querySelector('form textarea').disabled);
      assert.equal(await contact.isDisabled(),true);assert.equal(await switcher.isDisabled(),true);
      while(!hold) await new Promise(resolve=>setTimeout(resolve,1));
      assert.deepEqual(requests[0].body,{content:message,contact:address,signature,anonymous:!signature});
      assert.ok(!requests[0].headers.cookie,'feedback request must not send the same-origin test cookie');
      hold();hold=null;
      await page.getByRole('status').filter({hasText:'反馈已收到'}).waitFor();
      const expected=kind==='plain'?'本条只提交了反馈正文，未附署名和联系方式。':'本条反馈已附上'+(kind==='signed'?'署名和联系方式':'联系方式')+'。';
      await page.getByText(expected,{exact:true}).waitFor();
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
      if(process.env.BTH_FEEDBACK_AUDIT)await page.screenshot({path:path.join(process.env.BTH_FEEDBACK_AUDIT,'receipt-'+width+'-'+theme+'.png')});
      if(kind==='signed'){
        await page.getByRole('button',{name:'再写一条'}).click();await text.fill(message);
        assert.equal(await switcher.getAttribute('aria-checked'),'false');
        for (const [status,data,reason='未能确认反馈是否收到'] of [[200,{code:0,data:{}}],[500,valid],[200,{code:0,data:{id:'x',createdAt:'invalid'}}],[0,null],[400,{code:1,message:'反馈正文过短'},'反馈正文过短']]){
          http=status;reply=data;const pending=page.waitForRequest(r=>new URL(r.url()).pathname==='/api/feedback');
          await submit.click();await pending;
          while(!hold)await new Promise(resolve=>setTimeout(resolve,1));
          hold();hold=null;
          await page.getByRole('alert').filter({hasText:reason}).waitFor();
          assert.equal(await text.inputValue(),message);
          assert.equal(await text.isEnabled(),true);
          assert.equal(await page.getByText('反馈已收到',{exact:true}).count(),0);
        }
      }
      await ctx.close();
    }
  }finally{await browser.close();}
});
