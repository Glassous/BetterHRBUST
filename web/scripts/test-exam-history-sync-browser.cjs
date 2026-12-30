// Run after npm run build. All academic responses are local fixtures; no real account or server is contacted.
const assert = require('node:assert/strict');
const { test } = require('node:test');
const fs = require('node:fs/promises');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const origin = 'https://bth.test';
const dist = path.resolve(__dirname,'../dist');
const mime = { '.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml' };
const old = [{courseId:'old',courseName:'旧考试记录',time:'2026-04-05 09:00',location:'A310',property:'正常考试'}];
const examKey = 'better_hrbust_cache_exams';
const metaKey = 'better_hrbust_cache_sync_meta';
function exams(total,current,pages,...ids) {
  const rows = ids.map(id=>'<tr><td>'+id+'</td><td>课程'+id+'</td><td>2027-01-05 10:10</td><td>A310</td><td>正常考试</td></tr>').join('')
    || '<tr><td colspan="5">暂无考试记录</td></tr>';
  return '<title>考试安排</title><table class="datalist"><tr><th>课程号</th><th>课程名称</th><th>考试时间</th><th>考试地点</th><th>考试性质</th></tr>'+rows+
  '<tr class="classicLookPagingTag"><td colspan="5"><table><tr><td class="classicLookSummary">共 <b>'+total+'</b> 条，<b>'+current+'</b>/<b>'+pages+'</b> 页</td></tr></table></td></tr></table>';
}
const other = new Map([
  ['showPersonalInfo.do','<table class="form"><tr><th>用户名</th><td>2023000001</td><th>真实姓名</th><td>Fixture</td></tr></table>'],
  ['currcourse.jsdo','<a href="javascript:goto(\'studentid=12345&year=2025\')">x</a><select name="term"><option value="2" selected>秋</option></select><table class="infolist_tab"></table>'],
  ['studentOwnScore.do','<select name="year"><option value="2025">2025</option></select>'],
  ['studentSelfSchedule.jsdo','<a href="studentScheduleShowByTerm.do?studentId=12345">按学期</a>'],
  ['studentScheduleShowByTerm.do','<select id="syt12"><option value="base">学科基础课程 选课属性：必修 学分要求=26.5 门数要求=8</option></select>'],
  ['showTimetable.do','<table id="timetable"><tr class="infolist_hr_common"><td id="1-4367">&nbsp;</td></tr></table>'],
  ['viewCalendarInfo.do','<div class="curweek">第 <strong>11</strong> 周</div><div id="textwrapper"><p>同步成功的公告</p></div>']
]);
const extraScenario = {label:'no cache and network down',first:exams(2,1,2,'A'),second:'maintenance',secondStatus:503,want:[],calls:[1,2],failure:true,emptyCache:true};

for(const [width,colorScheme] of [[390,'light'],[390,'dark'],[1280,'light'],[1280,'dark']]){
  test('actual exam route sync preserves complete cache: '+width+' / '+colorScheme,{timeout:60000},async()=>{
    const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined});
    try{
      const ctx=await browser.newContext({viewport:{width,height:844},colorScheme,serviceWorkers:'block'});
      await ctx.addInitScript(({old,examKey,metaKey})=>{
        if(localStorage.getItem('examFixtureInitialized')) return;
        localStorage.setItem('examFixtureInitialized','true');
        localStorage.setItem('better_hrbust_has_session','true');
        localStorage.setItem('better_hrbust_cached_profile',JSON.stringify({studentNumber:'2023000001',internalId:'12345'}));
        localStorage.setItem(metaKey,JSON.stringify({lastSyncDate:new Date().toLocaleDateString('en-CA'),lastSyncAt:1}));
        localStorage.setItem(examKey,JSON.stringify(old));
      },{old,examKey,metaKey});
      const vectors = JSON.parse(await fs.readFile(path.resolve(__dirname,'../../shared/testdata/exam-history.json'),'utf8'));
      const scenarios = vectors.map(v=>({
        label:v.name,responses:v.responses,want:v.expectedIds??['old'],
        calls:v.responses.map((_,i)=>i+1),failure:v.expectedIds===null
      }));
      let active=scenarios[0]; let calls=[], recent=0, errors=[];
      const publicPage = await fs.readFile(path.resolve(__dirname,'../../android/app/src/test/resources/fixtures/0038-exam.all.html'),'utf8');
      const allScenarios=[...scenarios,extraScenario,{
        label:'real first page and 3 remaining pages',first:publicPage,
        later:[exams(31,2,4,...Array.from({length:10},(_,i)=>'X2-'+i)),exams(31,3,4,...Array.from({length:10},(_,i)=>'X3-'+i)),exams(31,4,4,'X4-0')],
        count:31,calls:[1,2,3,4]
      }];
      await ctx.route('**/*',async route=>{
        const url=new URL(route.request().url());
        if(url.origin!==origin) return route.abort();
        const name=url.pathname.split('/').at(-1);
        const html=(body,status=200)=>route.fulfill({contentType:'text/html; charset=utf-8',body,status});
        if(name==='studentQueryAllExam.do'){
          let page=Number(url.searchParams.get('pagingPageVLID')||1);
          calls.push(page);
          if(active.responses){
            const response=active.responses[page-1];
            return response ? html(response.html,response.status) : html('Unexpected page',404);
          }
          return html(page===1?active.first:(active.later?.[page-2]||active.second),page===2?(active.secondStatus||200):200);
        }
        if(name==='index.jsdo' && url.pathname.includes('/exam/')){recent++;return html(exams(1,1,1,'RECENT'));}
        if(url.pathname.startsWith('/academic/')){
          if(other.has(name))return html(other.get(name));
          return html('Unconfigured academic fixture',404);
        }
        const relative=url.pathname==='/exam'?'index.html':url.pathname.slice(1);
        try{return route.fulfill({contentType:mime[path.extname(relative)]||'application/octet-stream',body:await fs.readFile(path.join(dist,relative))});}
        catch{return route.fulfill({status:404,body:'not found'});}
      });
      const page=await ctx.newPage();
      page.on('pageerror',e=>errors.push(e.message));
      page.setDefaultTimeout(6000);
      await page.goto(origin+'/exam');
      await page.getByText(/共获取到.*1.*门考试安排/).waitFor();
      assert.equal(await page.evaluate(()=>document.documentElement.classList.contains('dark')),colorScheme==='dark');
      const failures=[];
      for(const scenario of allScenarios){
        active=scenario;calls=[];recent=0;
        await page.evaluate(({key,old})=>{localStorage.setItem(key,JSON.stringify(old));},{key:examKey,old:scenario.emptyCache?[]:old});
        await page.reload();
        const before=await page.evaluate(key=>JSON.parse(localStorage.getItem(key)).lastSyncAt,metaKey);
        const sync=page.getByRole('button',{name:'同步数据',exact:true});
        await sync.click();
        await page.waitForFunction(({key,before})=>JSON.parse(localStorage.getItem(key)).lastSyncAt!==before,{key:metaKey,before});
        const observed=await page.evaluate(({examKey,metaKey})=>({ids:JSON.parse(localStorage.getItem(examKey)).map(x=>x.courseId),error:JSON.parse(localStorage.getItem(metaKey)).lastError||''}),{examKey,metaKey});
        try {
          if (scenario.count) {
            assert.equal(observed.ids.length,scenario.count);
            assert.equal(observed.ids.at(-1),'X4-0');
          } else assert.deepEqual(observed.ids,scenario.want);
          assert.deepEqual(calls,scenario.calls);
          assert.equal(recent,0);
          assert.equal(observed.error.includes('考试：'),!!scenario.failure);
          assert.ok(await page.evaluate(()=>JSON.parse(localStorage.getItem('better_hrbust_cache_notices')).some(x=>x.content==='同步成功的公告')));
          const label=()=>page.getByText(new RegExp((scenario.failure?'本地记录':'共获取到')+'.*'+(scenario.count??scenario.want.length)+'.*门考试安排'));
          const notice=()=>page.getByRole('status').filter({hasText:scenario.emptyCache?'尚未获得完整考试安排':'考试同步未完成'});
          await label().waitFor();
          assert.equal(await notice().count(),scenario.failure?1:0);
          if(scenario.failure) {
            const metrics=await notice().evaluate(el=>{
              const [bg,fg]=[getComputedStyle(el).backgroundColor,getComputedStyle(el).color].map(x=>x.match(/\d+(?:\.\d+)?/g).slice(0,3).map(Number));
              const lum=rgb=>rgb.map(v=>v/255).map(v=>v<=0.04045?v/12.92:((v+0.055)/1.055)**2.4).reduce((a,v,i)=>a+v*[0.2126,0.7152,0.0722][i],0);
              const vals=[lum(bg),lum(fg)].sort((a,b)=>a-b);
              return {contrast:(vals[1]+.05)/(vals[0]+.05),fits:el.scrollWidth<=el.clientWidth+1,icon:!!el.querySelector('svg g > *')};
            });
            assert.ok(metrics.contrast>=4.5&&metrics.fits&&metrics.icon,JSON.stringify(metrics));
          }
          await page.reload();
          await label().waitFor();
          assert.equal(await notice().count(),scenario.failure?1:0);
          if(scenario.emptyCache) await page.getByText('暂时无法确认是否有近期考试安排。').waitFor();
          assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
        }catch(error){failures.push(scenario.label+': '+error.message);}
      }
      assert.deepEqual(errors,[]);
      assert.deepEqual(failures,[]);
    }finally{await browser.close();}
  });
}
