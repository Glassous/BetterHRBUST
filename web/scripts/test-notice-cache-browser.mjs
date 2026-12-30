// Exercise the actual notice route and selectors in Chromium with synthetic academic HTML.
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {createServer} from 'vite';
const {chromium}=createRequire(import.meta.url)(process.env.PLAYWRIGHT_MODULE_PATH||'playwright');
const server=await createServer({server:{port:0,host:'127.0.0.1'},logLevel:'error'});
let browser;
try {
 await server.listen();
 const url=server.resolvedUrls.local[0];
 browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined});
 const page=await browser.newPage({viewport:{width:390,height:844},reducedMotion:'reduce'});
 const errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/*',route=>{
  const r=new URL(route.request().url());return r.origin===new URL(url).origin&&!r.pathname.startsWith('/academic/')?route.continue():route.abort();
 });
 await page.addInitScript(()=>{
  if(localStorage.getItem('notice-test'))return;
  localStorage.setItem('notice-test','1');
  localStorage.setItem('better_hrbust_has_session','true');
  localStorage.setItem('better_hrbust_cached_profile',JSON.stringify({studentNumber:'sample-a',internalId:'a'}));
  const d=new Date();localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:[d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-')}));
  localStorage.setItem('better_hrbust_cache_notices_weeks',JSON.stringify({3:[{title:'不可归属的旧缓存'}]}));
 });
 await page.goto(url);
 async function wire(){
  await page.evaluate(async()=>{
   const {useSession}=await import('/src/composables/useSession.js');
   const {useAcademicData}=await import('/src/composables/useAcademicData.js');
   const {academicApi:api}=await import('/src/services/academic/api.js');
   const {parseCalendarInfo}=await import('/src/services/academic/parser.js');
   const s=useSession(),data=useAcademicData();
   let term='1',owner='sample-a',sid='a',badWeek=0;const hold=new Set(),waiters=[],calls=[];
   const parsed=(title,week)=>parseCalendarInfo('<div class="curweek">2026秋 第<strong>'+week+'</strong>周</div><div id="textwrapper">'+(title?'<p>'+title+'</p>':'')+'</div>');
   Object.assign(api,{
    getPersonalInfo:async()=>({studentNumber:owner}),getStudentContext:async()=>({studentId:sid,year:'2026',term,courses:[]}),
    getScores:async()=>({scores:[]}),getCurriculumPlan:async()=>({groups:[]}),getExams:async()=>[],
    getTimetable:async()=>({cells:[],unarranged:[]}),
    getCalendarInfo:async week=>{
     const actual=week||s.currentWeek.value;const recorded=term;
     calls.push([recorded,actual]);
     if(hold.has(actual)) await new Promise(resolve=>waiters.push({week:actual,resolve}));
     if(badWeek===actual)return parseCalendarInfo('<p>反向代理临时错误</p>');
     return parsed(actual===7?'':('学期'+recorded+' 第'+actual+'周公告'),actual);
    }
   });
   window.flow={data,s,calls,waiters,
    term:v=>term=v,hold:v=>hold.add(v),release:v=>{hold.delete(v);waiters.filter(w=>w.week===v).forEach(w=>w.resolve());},
    bad:v=>badWeek=v,
    sync:()=>data.refreshAll(),load:week=>data.loadNoticesForWeek(week)
   };
  });
 }
 await wire();
 await page.evaluate(()=>flow.sync());
 await page.evaluate(()=>flow.s.navigateTo('notice'));
 const select=page.getByRole('button',{name:'周次筛选'});
 async function choose(week){
  await select.click();
  await page.getByRole('option',{name:'第 '+week+' 周',exact:true}).click();
 }
 await choose(3);await page.getByText('学期1 第3周公告',{exact:true}).waitFor();
 assert.equal(await page.getByText('不可归属的旧缓存',{exact:true}).count(),0);
 // Complete separate concurrent weeks out of order, and share one same-week call.
 await page.evaluate(()=>{
  flow.hold(4);flow.hold(5);window.p4=flow.load(4);window.p5=flow.load(5);window.p5b=flow.load(5);
 });
 await page.waitForFunction(()=>flow.waiters.length===2);
 await page.evaluate(()=>flow.release(5));await page.evaluate(()=>p5);
 await page.evaluate(()=>flow.release(4));await page.evaluate(()=>Promise.all([p4,p5b]));
 await choose(4);await page.getByText('学期1 第4周公告',{exact:true}).waitFor();
 await choose(5);await page.getByText('学期1 第5周公告',{exact:true}).waitFor();
 assert.equal(await page.evaluate(()=>flow.calls.filter(c=>c[1]===4).length),1);
 assert.equal(await page.evaluate(()=>flow.calls.filter(c=>c[1]===5).length),1);
 // Malformed proxy HTML shows failure state, not the truthful empty-result message.
 await page.evaluate(()=>flow.bad(6));await choose(6);
 await page.getByText('本周公告加载失败，请检查网络后重试',{exact:true}).waitFor();
 await page.evaluate(()=>flow.bad(0));await page.getByRole('button',{name:'重新加载'}).click();
 await page.getByText('学期1 第6周公告',{exact:true}).waitFor();
 await choose(7);await page.getByText('本周教务在线暂无最新运行公告通知',{exact:true}).waitFor();
 await choose(3);await choose(7);await page.getByText('本周教务在线暂无最新运行公告通知',{exact:true}).waitFor();
 assert.equal(await page.evaluate(()=>flow.calls.filter(c=>c[1]===7).length),1);
 await choose(3);await page.getByText('学期1 第3周公告',{exact:true}).waitFor();
 for(const width of [390,1280]){
  await page.setViewportSize({width,height:900});
  for(const theme of ['light','dark']){
   await page.evaluate(async t=>{const {useTheme}=await import('/src/composables/useTheme.js');useTheme().setTheme(t);},theme);
   await page.waitForFunction(t=>document.documentElement.classList.contains('dark')===(t==='dark'),theme);
   await page.getByRole('button',{name:'周次筛选'}).scrollIntoViewIfNeeded();
   const title=page.getByText('学期1 第3周公告',{exact:true});
   assert.equal(await title.evaluate(el=>el.scrollWidth<=el.clientWidth+1),true);
  }
 }
 // Late previous-term request cannot repopulate the new cache or replace the selected week.
 await page.evaluate(()=>{flow.hold(8);window.old=flow.load(8).then(()=>false,()=>true);});await page.waitForFunction(()=>flow.waiters.some(w=>w.week===8));
 await page.evaluate(()=>{flow.term('2');});await page.evaluate(()=>flow.sync());
 await page.getByText('学期2 第3周公告',{exact:true}).waitFor();
 await page.evaluate(()=>flow.release(8));assert.equal(await page.evaluate(()=>old),true);
 assert.equal(await page.getByText('学期1 第3周公告',{exact:true}).count(),0);
 // Same-day reopening may reuse this freshly verified scoped cache without querying.
 await page.reload();await wire();
 await choose(3);await page.getByText('学期2 第3周公告',{exact:true}).waitFor();
 assert.equal(await page.evaluate(()=>flow.calls.filter(c=>c[1]===3).length),0);
 // A dated older entry can still be read when the campus connection fails.
 await page.evaluate(()=>{
  const key='better_hrbust_cache_notice_weeks_v2';const stored=JSON.parse(localStorage.getItem(key));
  stored.weeks[3].date='2026-12-29';localStorage.setItem(key,JSON.stringify(stored));
 });
 await page.reload();await wire();await page.evaluate(()=>flow.bad(3));await choose(3);
 await page.getByText('学期2 第3周公告',{exact:true}).waitFor();
 await page.getByText('显示 2026-12-29 的缓存 · 重新连接教务可更新',{exact:true}).waitFor();
 assert.deepEqual(errors,[]);
 console.log('通过：公告真实入口、同名周次跨学期、旧版缓存隔离、并发回写、同周去重、错误与真实空态、重试、迟到旧请求拒绝、同日重开、浅深色和双屏宽。');
}finally{if(browser)await browser.close();await server.close();}
