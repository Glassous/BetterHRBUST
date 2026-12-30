const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const script=fs.readFileSync(path.join(__dirname,'../dist-userscript/better-hrbust.user.js'),'utf8');
const entry='http://jwzx.hrbust.edu.cn/academic/student/currcourse/currcourse.jsdo';
const fixed=Date.parse('2026-12-30T13:08:00+08:00');
const courses=[
 {courseId:'Q',courseName:'软件质量保证与测试技术',credit:2,examWay:'分散考核：平时20%+期末60%+实验20%',property:'必修'},
 {courseId:'S',courseName:'软件体系结构与设计模式',credit:3,examWay:'考试',property:'必修'},
 {courseId:'P',courseName:'待考实验',credit:1,property:'必修'}
];
const originalExams=[
 {courseId:'X',courseName:'已考算法',time:'2026-12-24 08:10-09:50'},
 {courseId:'Q',courseName:courses[0].courseName,time:'2026-12-30 15:30--17:10',property:'正常考试'},
 {courseId:'S',courseName:courses[1].courseName,time:'2027-01-05 10:10-11:50'},
 {courseId:'P',courseName:courses[2].courseName,time:'时间待定'}
];
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH});
 try{
 const page=await browser.newPage({viewport:{width:1440,height:950}});
 const calls=[],errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/*',r=>{
   if(r.request().isNavigationRequest()&&r.request().url()===entry)return r.fulfill({contentType:'text/html',body:'<html><body></body></html>'});
   calls.push(r.request().url());return r.abort();
 });
 async function open(account,exams=originalExams){
   await page.goto(entry);
   await page.evaluate(({account,exams,courses,fixed})=>{
     const put=(k,v)=>localStorage.setItem('better_hrbust_'+k,JSON.stringify(v));
     const RealDate=Date;window.Date=class extends RealDate{constructor(...args){super(...(args.length?args:[fixed]));}static now(){return fixed;}};
     const d=new Date(),date=[d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');
     put('has_session',true);put('cache_sync_meta',{lastSyncDate:date,lastSyncAt:fixed});
     put('cached_profile',{studentNumber:account,internalId:account,realName:'示例'});
     put('cache_exams',exams);put('cache_current_courses',courses);
   },{account,exams,courses,fixed});
   await page.addScriptTag({content:script});
   await page.getByRole('button',{name:'考试日程与倒计时',exact:true}).click();
   const plan=page.locator('details.revision-plan');
   await plan.locator('.plan-heading').click();
   return plan;
 }
 let plan=await open('A');
 const shell=plan.getByRole('region',{name:'各课程复习任务'});
 assert.equal(await shell.getByText('已考算法',{exact:true}).count(),0);
 await shell.getByText('考核方式：分散考核：平时20%+期末60%+实验20%',{exact:true}).waitFor();
 await plan.getByText(/考试日期待定/).waitFor();
 const originalCache=await page.evaluate(()=>localStorage.getItem('better_hrbust_cache_exams'));
 const first=plan.getByRole('button',{name:/完成 软件质量保证与测试技术 梳理考点与复习资料 60 分钟/});
 await first.click();
 assert.match(await plan.locator('.plan-total').innerText(),/60\s*\/\s*540 分钟/);
 const budget=plan.getByRole('spinbutton',{name:/每日复习预算/});
 await budget.fill('120');await budget.press('Tab');
 assert.match(await plan.getByRole('region',{name:'今日复习'}).innerText(),/120\s*\/\s*120 分钟/);
 await plan.getByLabel('新增任务 软件质量保证与测试技术').fill('补做黑盒用例');
 const q=plan.locator('.exam-plan').filter({hasText:'考核方式：分散考核：平时20%+期末60%+实验20%'});
 await q.getByRole('button',{name:'添加',exact:true}).click();
 await q.getByLabel('任务名称 补做黑盒用例').waitFor();
 await q.getByRole('checkbox',{name:'整项完成 补做黑盒用例'}).check();
 const length=q.getByLabel('任务时长 补做黑盒用例');
 await length.fill('45');await length.press('Tab');
 assert.equal(await q.getByRole('checkbox',{name:'整项完成 补做黑盒用例'}).isChecked(),false);
 assert.match(await q.innerText(),/30\s*\/\s*45 分钟/);
 assert.equal(await page.evaluate(()=>localStorage.getItem('better_hrbust_cache_exams')),originalCache);
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(850);
 for(const colorScheme of ['light','dark']){
   await page.emulateMedia({colorScheme});
   await page.waitForFunction(dark=>document.documentElement.classList.contains('dark')===dark,colorScheme==='dark');
   await page.waitForTimeout(700);
   const overflow = await plan.evaluate(el=>({width:el.clientWidth,scroll:el.scrollWidth,overflow:[...el.querySelectorAll('*')].filter(node=>node.getBoundingClientRect().right>el.getBoundingClientRect().right+1).map(node=>[node.tagName,node.className?.baseVal||node.className,node.getBoundingClientRect().width]).slice(0,12)}));
   if(overflow.scroll>overflow.width+1) console.log(JSON.stringify(overflow));
   assert.ok(overflow.scroll<=overflow.width+1);
   assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
   assert.ok(await plan.locator('.complete-button').first().evaluate(el=>el.offsetHeight>=44));
   if(process.env.REVISION_SCREENSHOTS){await plan.locator('.plan-metrics').screenshot({path:path.join(process.env.REVISION_SCREENSHOTS,colorScheme+'-metrics.png')});await q.locator('.exam-task-list').screenshot({path:path.join(process.env.REVISION_SCREENSHOTS,colorScheme+'-tasks.png')});}
 }
 await page.setViewportSize({width:1440,height:950});
 const moved=[...originalExams];moved[1]={...moved[1],time:'2026-12-31 15:30-17:10'};
 plan=await open('A',moved);
 assert.equal(await plan.getByRole('spinbutton',{name:/每日复习预算/}).inputValue(),'120');
 await plan.getByLabel('任务名称 补做黑盒用例').waitFor();
 plan=await open('B',moved);
 assert.equal(await plan.getByRole('spinbutton',{name:/每日复习预算/}).inputValue(),'180');
 assert.equal(await plan.getByLabel('任务名称 补做黑盒用例').count(),0);
 plan=await open('A',moved);
 await plan.getByLabel('任务名称 补做黑盒用例').waitFor();
 // LocalStorage failure is reported, with retry after restoring the storage implementation.
 await page.evaluate(()=>{const original=Storage.prototype.setItem;window.restorePlanStorage=()=>Storage.prototype.setItem=original;
   Storage.prototype.setItem=function(k,v){if(k.startsWith('better_hrbust_revision_plan_v1:'))throw new Error('quota');return original.call(this,k,v);}});
 await plan.getByRole('spinbutton',{name:/每日复习预算/}).fill('150');await plan.getByRole('spinbutton',{name:/每日复习预算/}).press('Tab');
 await plan.getByText('本地保存未成功，当前修改仍在本页。',{exact:true}).waitFor();
 await page.evaluate(()=>window.restorePlanStorage());
 await plan.getByRole('button',{name:'重试保存'}).click();
 await plan.getByText('计划仅保存在当前账号的本机',{exact:true}).waitFor();
 plan=await open('A',moved);
 assert.equal(await plan.getByRole('spinbutton',{name:/每日复习预算/}).inputValue(),'150');
 assert.deepEqual(calls,[]);assert.deepEqual(errors,[]);
 console.log('真实考试页：按教务课程安排、部分完成、预算、自定义任务、任务时长修改、改期保留、A/B/A隔离、浅深窄屏、本地保存失败重试、教务缓存不变全部通过。');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
