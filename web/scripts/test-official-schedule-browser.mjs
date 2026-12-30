// Run from web/: PLAYWRIGHT_MODULE_PATH=/path/to/playwright node scripts/test-official-schedule-browser.mjs
// CHROMIUM_PATH is optional. Everything including the academic API is local to this process.
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { createServer } from 'vite';
const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const server = await createServer({ server: { port: 0, host: '127.0.0.1' }, logLevel: 'error' });
let browser;
try {
  await server.listen();
  const url = server.resolvedUrls.local[0];
  browser = await chromium.launch({executablePath:process.env.CHROMIUM_PATH || undefined});
  const page = await browser.newPage({viewport:{width:390,height:844},timezoneId:"America/Los_Angeles",reducedMotion:"reduce"});
  await page.clock.setFixedTime(new Date("2026-12-30T04:00:00Z"));
  const errors = []; page.on('pageerror', e=>errors.push(e.message));
  await page.route('**/*', route => {
    const request = new URL(route.request().url());
    if (request.origin !== new URL(url).origin || request.pathname.startsWith('/academic/')) return route.abort();
    return route.continue();
  });
  await page.addInitScript(()=>{
    localStorage.setItem('better_hrbust_has_session','true');
    localStorage.setItem('saved_student_number','sample-a');
    localStorage.setItem('better_hrbust_cached_profile',JSON.stringify({studentNumber:'sample-a',internalId:'a'}));
    const now=new Date();
    localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({
      lastSyncDate:[now.getFullYear(),String(now.getMonth()+1).padStart(2,'0'),String(now.getDate()).padStart(2,'0')].join('-')
    }));
  });
  await page.goto(url);
  await page.evaluate(async()=>{
    const {useSession} = await import('/src/composables/useSession.js');
    const {useAcademicData}=await import('/src/composables/useAcademicData.js');
    const {academicApi:api}=await import('/src/services/academic/api.js');
    const {parseTimetable}=await import('/src/services/academic/parser.js');
    const s=useSession(), data=useAcademicData();
    let account='sample-a', sid='a', term='2',year='46',room='A310', missing=false,fail=false,emptyBase=false,missingId=false,examples=false;
    const html=(mode)=> {
      const count=(mode==='BASE'?12:6) - (missing?1:0);
      return '<table id="timetable">'+Array.from({length:count},(_,r)=>
        '<tr class="infolist_hr_common"><th>节</th>'+Array.from({length:7},(_,d)=>
          '<td id="'+(d+1)+'-'+(4367+r)+'">'+(d===0&&r===0&&!(mode==='BASE'&&emptyBase)?'&lt;&lt;算法&gt;&gt;;2<br>'+room+'<br>教师甲<br>1-16周<br>讲课': examples&&r===1&&d<5?'&lt;&lt;软件体系结构与设计模式（实验课程）'+(d+1)+'&gt;&gt;;'+(d+3)+'<br>西区新教学楼A10'+(d+1)+'<br>教师乙<br>2-12周(双)<br>讲课':'')+'</td>').join('')+'</tr>').join('')+'</table>';
    };
    const parse=(mode)=>parseTimetable(html(mode),mode);
    Object.assign(api,{
      getPersonalInfo:async()=>({studentNumber:account}),getStudentContext:async()=>({studentId:missingId?'':sid,year,term,courses:[]}),
      login:async()=>({success:true}),logout:async()=>({success:true}),
      getScores:async()=>({scores:[]}),getCurriculumPlan:async()=>({groups:[]}),getExams:async()=>[],
      getCalendarInfo:async()=>({notices:[]}),getTimetable:async({sectionType})=>{
        if(fail&&sectionType==='BASE') throw Error('模拟小节课表失败');
        return parse(sectionType);
      }
    });
    window.flow={data,async sync(){return (await data.refreshAll()).success;},room(value){room=value;},
      emptyBase(value){emptyBase=value;},missingId(value){missingId=value;},
      examples(value){examples=value;},
      missing(value){missing=value;},fail(value){fail=value;},term(value){term=value;},year(value){year=value;},
      async reauth(){return s.login({username:account,password:"synthetic-fixture",captcha:"0000",remember:false});},
      switchAccount(){account='sample-b';sid='b';s.studentNumber.value=account;s.studentId.value=sid;},
      overlay(){ data.upsertTimetableReschedule({week:3,targetWeek:3,targetDay:3,targetCombineSection:2,location:'C111',
        sourceMatch:{courseName:'算法',courseSeq:'2',originDay:1,originCombineSection:1,originTeacher:'教师甲',originLocation:'A310'}});}
    };
    s.navigateTo('timetable');
  });
  const summary=page.locator('summary').filter({hasText:'教务课表变更'});
  const sync=()=>page.evaluate(()=>window.flow.sync());
  assert.equal(await sync(),true); assert.equal(await summary.count(),0);
  await page.evaluate(()=>{flow.overlay();flow.room('B205');flow.fail(true);});
  assert.equal(await sync(),false); assert.equal(await summary.count(),0);
  await page.evaluate(()=>{flow.fail(false);flow.missing(true);});
  assert.equal(await sync(),true); assert.equal(await summary.count(),0);
  await page.evaluate(()=>{flow.missing(false);flow.emptyBase(true);}); await sync();
  assert.equal(await summary.count(),0);
  await page.evaluate(()=>{flow.emptyBase(false);flow.missingId(true);}); await sync();
  assert.equal(await summary.count(),0);
  await page.evaluate(()=>flow.missingId(false));
  assert.equal(await sync(),true);
  if (await page.getByRole('button',{name:'查看本学期课程表'}).count())
    await page.getByRole('button',{name:'查看本学期课程表'}).click();
  await summary.click(); const panel=summary.locator('..');
  assert.match(await panel.innerText(),/教室调整/);assert.match(await panel.innerText(),/A310/);
  assert.match(await panel.innerText(),/B205/);assert.match(await panel.innerText(),/本地安排.*C111/);
  await page.evaluate(()=>{
    const set=Storage.prototype.setItem;
    window.restoreFixtureStorage=()=>{Storage.prototype.setItem=set};
    Storage.prototype.setItem=function(k,v){if(k==='better_hrbust_cache_official_changes_v1')throw Error('fixture quota');return set.call(this,k,v)};
  });
  await panel.getByRole('button',{name:'标为已读'}).click();
  assert.match(await summary.innerText(),/未读/);
  assert.match(await panel.getByRole('status').innerText(),/未保存/);
  await page.evaluate(()=>restoreFixtureStorage());
  await panel.getByRole('button',{name:'标为已读'}).click();
  assert.match(await summary.innerText(),/已读/);
  assert.equal(await sync(),true);
  await panel.getByRole('button',{name:'撤销已读'}).click(); assert.match(await summary.innerText(),/未读/);
  assert.equal(await page.evaluate(()=>flow.data.timetableReschedules.value.length),1);
  const staleRevision=await page.evaluate(()=>flow.data.officialChangesRevision.value);
  assert.equal((await page.evaluate(()=>flow.reauth())).success,true);
  assert.equal(await sync(),true);
  assert.match(await summary.innerText(),/未读/);
  await page.evaluate(()=>flow.examples(true)); await sync();
  assert.equal(await page.evaluate(rev=>flow.data.setChangesRead(true,rev),staleRevision),false);
  assert.match(await summary.innerText(),/未读/);
  if(!(await summary.locator('..').evaluate(el=>el.open))) await summary.click();
  await page.waitForFunction(()=>document.querySelector('.changes li')&&document.querySelectorAll('.changes li').length===6);
  for(const width of [390,1280]){
    await page.setViewportSize({width,height:900});
    for(const theme of ['light','dark']){
      await page.evaluate(async t=>{ const {useTheme}=await import('/src/composables/useTheme.js'); useTheme().setTheme(t); },theme);
      await page.waitForFunction(t=>document.documentElement.classList.contains('dark')===(t==='dark'),theme);
      await summary.scrollIntoViewIfNeeded();
      assert.equal(await panel.evaluate(el=>el.scrollWidth<=el.clientWidth),true);
      assert.ok(await panel.evaluate(el=>Array.from(el.querySelectorAll('li,dd')).every(n=>n.scrollWidth<=n.clientWidth+1)));
      const colors=await panel.evaluate(el=>[getComputedStyle(el).backgroundColor,getComputedStyle(el.querySelector('dd')).color]);
      assert.ok(colors.every(c=>c.startsWith('rgb')));
      if(process.env.VISUAL_CHECK_DIR) await panel.screenshot({path:process.env.VISUAL_CHECK_DIR+'/'+width+'-'+theme+'.png',animations:'disabled'});
      console.log('布局检查',width,theme,colors.join(' / '));
    }
  }
  // School's new term begins while browser local time is still February 28.
  const oldScope=await page.evaluate(()=>JSON.parse(localStorage.getItem('better_hrbust_cache_official_changes_v1')).scope);
  await page.clock.setFixedTime(new Date('2027-02-28T16:30:00Z'));
  await page.evaluate(()=>flow.data.refreshOfficialScheduleClock());
  assert.equal(await summary.count(),0);
  // A context responding with last semester must not relabel the journal.
  await page.evaluate(()=>flow.room('X101')); await sync();
  assert.equal(await summary.count(),0);
  assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('better_hrbust_cache_official_changes_v1')).scope),oldScope);
  await page.evaluate(()=>{flow.term('1');flow.year('47');flow.room('X201')});await sync();
  assert.equal(await summary.count(),0);
  await page.evaluate(()=>flow.room('X202'));await sync();
  assert.equal(await summary.count(),1);
  await page.evaluate(()=>{flow.switchAccount();flow.room('Y102');}); await sync();
  assert.equal(await summary.count(),0);
  assert.deepEqual(errors,[]);
  console.log('通过：真实课表页面、首次建档、部分失败、残缺 HTML、教室前后对照、本地调课保留、已读撤销与写入失败、同号重登、迟到确认、跨时区学期和换号。');
} finally {
  if(browser) await browser.close();
  await server.close();
}
