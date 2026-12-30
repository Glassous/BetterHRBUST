// Run against the real timetable view with synthetic academic responses and no external network.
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
 const page=await browser.newPage({viewport:{width:390,height:844}});
 const errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/*',route=>{
  const r=new URL(route.request().url());
  return r.origin===new URL(url).origin&&!r.pathname.startsWith('/academic/')?route.continue():route.abort();
 });
 await page.addInitScript(()=>{
  if(localStorage.getItem('test-seeded')) return;
  localStorage.setItem('test-seeded','1');
  localStorage.setItem('better_hrbust_has_session','true');
  localStorage.setItem('better_hrbust_cached_profile',JSON.stringify({studentNumber:'sample-a',internalId:'a'}));
  const now=new Date();
  localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:[now.getFullYear(),String(now.getMonth()+1).padStart(2,'0'),String(now.getDate()).padStart(2,'0')].join('-')}));
  localStorage.setItem('better_hrbust_cache_timetable_custom',JSON.stringify([{id:'legacy-lab',courseName:'旧实践课',week:3,day:1,slotPeriod:2},...Array.from({length:4},(_,i)=>({id:'legacy-'+i,courseName:'软件体系结构与设计模式（课程实验练习与综合实践）'+(i+1),week:4+i,day:2,slotPeriod:2,location:'西区新教学楼A310'}))]));
 });
 await page.goto(url);
 async function wire(){
  await page.evaluate(async()=>{
   const {useSession}=await import('/src/composables/useSession.js');
   const {useAcademicData}=await import('/src/composables/useAcademicData.js');
   const {academicApi:api}=await import('/src/services/academic/api.js');
   const {applyTimetableProposal}=await import('/src/services/ai/tools.js');
   const s=useSession(),data=useAcademicData();
   let account='sample-a',sid='a',term='1',fail=false;
   const origin={courseName:'算法',courseSeq:'2',day:1,sectionIndex:1,teacher:'教师甲',location:'A310',weeks:'1-16周'};
   Object.assign(api,{
    getPersonalInfo:async()=>({studentNumber:account}),getStudentContext:async()=>({studentId:sid,year:'2026',term,courses:[]}),
    login:async()=>({success:true}),logout:async()=>{},
    getScores:async()=>({scores:[]}),getCurriculumPlan:async()=>({groups:[]}),getExams:async()=>[],
    getCalendarInfo:async()=>({notices:[]}),getTimetable:async({sectionType})=>{
     if(fail&&sectionType==='BASE') throw Error('小节课表失败');
     return {cells:[origin],unarranged:[]};
    }
   });
   const sourceMatch={courseName:'算法',courseSeq:'2',originDay:1,originCombineSection:1,originTeacher:'教师甲',originLocation:'A310'};
   window.flow={data,session:s,applyTimetableProposal,
    sync:()=>data.refreshAll(),term:v=>{term=v;},fail:v=>{fail=v;},
    add(){
     data.upsertTimetableReschedule({id:'move',sourceMatch,week:3,targetDay:2,targetCombineSection:3,location:'B201'});
     data.addTimetableCancelledCourse({id:'cancel',sourceMatch,week:4});
     data.upsertCustomCourse({id:'lab',courseName:'第一学期实验',week:3,day:1,slotPeriod:3});
    },counts:()=>[data.timetableReschedules.value.length,data.timetableCancelledCourses.value.length,data.timetableCustomCourses.value.length],
    async reauth(){return s.login({username:account,password:'synthetic',captcha:'0000'});},
    async as(newAccount,newSid) {
      await s.logout();
      account=newAccount;sid=newSid;
      return s.login({username:account,password:'synthetic',captcha:'0000'});
    }
   };
   s.navigateTo('timetable');
  });
 }
 await wire();
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[0,0,0]);
 await page.evaluate(()=>flow.sync());
 const holiday=page.getByRole('button',{name:'查看本学期课程表'});if(await holiday.count())await holiday.click();
 const legacy=page.locator('summary').filter({hasText:'旧版本的本地课程'});
 await legacy.click();
 const panel=legacy.locator('..');
 if(!process.env.SKIP_VISUAL_CHECK)for(const width of [390,1280]){
   await page.setViewportSize({width,height:900});
   for(const theme of ['light','dark']){
    await page.evaluate(async t=>{ const {useTheme}=await import('/src/composables/useTheme.js'); useTheme().setTheme(t); },theme);
    await page.waitForFunction(t=>document.documentElement.classList.contains('dark')===(t==='dark'),theme);
    assert.equal(await panel.evaluate(el=>el.scrollWidth<=el.clientWidth),true);
    assert.ok(await panel.evaluate(el=>Array.from(el.querySelectorAll('li,button')).every(n=>n.scrollWidth<=n.clientWidth+1)));
    assert.ok(await page.getByRole('button',{name:'恢复到本学期'}).first().isEnabled());
    if(process.env.VISUAL_CHECK_DIR)await panel.screenshot({path:process.env.VISUAL_CHECK_DIR+'/'+width+'-'+theme+'.png',animations:'disabled'});
    console.log('旧版记录恢复布局',width,theme);
   }
 }
 await page.getByRole('button',{name:'恢复到本学期'}).first().click();
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[0,0,1]);
 await page.evaluate(()=>{flow.add();window.oldProposal={overlayScope:flow.data.localOverlayScope.value,type:'add_course',entries:[{id:'late',courseName:'过期提案'}]};});
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[1,1,2]);
 await page.reload();await wire();
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[1,1,2],'同日重新打开仍读到已归属的本地课程');
 await page.evaluate(()=>{flow.term('2');flow.fail(true);});await page.evaluate(()=>flow.sync());
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[0,0,0],'换学期且同步失败时不能沿用旧安排');
 assert.equal(await page.evaluate(()=>flow.data.upsertCustomCourse({courseName:'未确认学期'})),null);
 await page.evaluate(()=>{flow.fail(false);});await page.evaluate(()=>flow.sync());
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[0,0,0],'同名同节的教务课程也不继承旧安排');
 assert.equal(await page.evaluate(()=>flow.applyTimetableProposal({overlayScope:JSON.stringify(['sample-a','a','2026','1']),type:'add_course',entries:[{courseName:'过期提案'}]},flow.data)),false);
 await page.evaluate(()=>flow.data.upsertCustomCourse({id:'lab',courseName:'第二学期实验',week:3,day:1,slotPeriod:3}));
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[0,0,1]);
 assert.equal((await page.evaluate(()=>flow.reauth())).success,true);
 await page.evaluate(()=>flow.sync());
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[0,0,1],'同账号重新登录不得清除手工安排');
 await page.evaluate(()=>flow.term('1'));await page.evaluate(()=>flow.sync());
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[1,1,2],'切回已知学期可读回旧记录');
 const cancelCard=page.getByRole('button',{name:'恢复显示',exact:true});
 const holiday2=page.getByRole('button',{name:'查看本学期课程表'});if(await holiday2.count())await holiday2.click();
 await cancelCard.first().click();assert.deepEqual(await page.evaluate(()=>flow.counts()),[1,0,2]);
 assert.ok(await page.evaluate(()=>flow.data.legacyOverrides.value.length>0));
 assert.equal((await page.evaluate(()=>flow.as('sample-b','b'))).success,true);
 await page.evaluate(()=>flow.sync());
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[0,0,0],'B cannot read A archived timetable');
 assert.equal(await page.evaluate(()=>flow.data.legacyOverrides.value.length),0,'B cannot read A pending legacy records');
 assert.equal(await page.evaluate(()=>flow.data.adoptLegacyOverride('custom','legacy-0')),false,'B cannot claim A legacy records');
 assert.equal((await page.evaluate(()=>flow.as('sample-a','a'))).success,true);
 await page.evaluate(()=>flow.sync());
 await page.evaluate(()=>flow.session.navigateTo('timetable'));
 const holiday3=page.getByRole('button',{name:'查看本学期课程表'});if(await holiday3.count())await holiday3.click();
 assert.deepEqual(await page.evaluate(()=>flow.counts()),[1,0,2],'A returns to preserved scoped archive');
 assert.ok(await page.evaluate(()=>flow.data.legacyOverrides.value.length>0),'A pending legacy records still exist');
 const remaining=page.getByRole('button',{name:'恢复到本学期'});
 if(!(await remaining.first().isVisible()))await legacy.click();
 while(await remaining.count()) await remaining.first().click();
 assert.equal(await legacy.count(),0,'全部恢复后不再占用课表工具栏');
 assert.deepEqual(errors,[]);
 console.log('通过：真实课表页面恢复旧版课程、调课/停课/实验课按学期隔离、离线重开、失败同步、AI 过期提案拒绝、同账号重新登录、切回历史学期、停课恢复操作。');
}finally{if(browser)await browser.close();await server.close();}
