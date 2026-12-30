// npm run build:userscript then run node scripts/test-recommend-status-browser.cjs
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const script = fs.readFileSync(path.join(__dirname,'../dist-userscript/better-hrbust.user.js'),'utf8');
const row=(name,property,score,extra={})=>({courseId:name,courseName:name,property,score,credit:2,year:'2026',term:'秋',pending:false,passed:Number(score)>=60,...extra});
async function run(browser,{college,grade,studentType="普通本科",scores,dark=false,label,source,details}) {
  const page=await browser.newPage({viewport:{width:1440,height:950},colorScheme:dark?'dark':'light'});
  const errors=[],calls=[];
  page.on('pageerror',e=>errors.push(e.message));
  const entry='http://jwzx.hrbust.edu.cn/academic/student/currcourse/currcourse.jsdo';
  await page.route('**/*',r=>{
    if(r.request().isNavigationRequest() && r.request().url()===entry) return r.fulfill({contentType:'text/html',body:'<html><body></body></html>'});
    calls.push(r.request().url());return r.abort();
  });
  await page.goto(entry);
  await page.evaluate(({college,grade,studentType,scores})=>{
    const put=(k,v)=>localStorage.setItem('better_hrbust_'+k,JSON.stringify(v));
    const d=new Date(),date=[d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');
    put('has_session',true);
    put('cache_sync_meta',{lastSyncDate:date,lastSyncAt:d.getTime()});
    put('cached_profile',{studentNumber:'SYNTHETIC-ID',internalId:'SYNTHETIC-INTERNAL',realName:'合成学生',college,grade,studentType});
    put('cache_scores',scores);
  },{college,grade,studentType,scores});
  await page.addScriptTag({content:script});
  await page.getByRole('button',{name:'成绩与GPA分析',exact:true}).click();
  const card=page.getByRole('region',{name:'推免成绩条件自检'});
  await card.getByText(label,{exact:true}).waitFor();
  for(const detail of details) assert.match(await card.innerText(),detail);
  const link=card.getByRole('link',{name:/查看学院细则/});
  assert.equal(await link.count(),source?1:0);
  if(source) assert.equal(await link.getAttribute('href'),source);
  else assert.doesNotMatch(await card.innerText(),/\/\s*2/);
  await page.setViewportSize({width:390,height:844});
  await page.waitForTimeout(550);
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  assert.ok(await card.evaluate(el=>el.scrollWidth<=el.clientWidth+1));
  assert.deepEqual(errors,[]);
  assert.deepEqual(calls,[]);
  await page.close();
}
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH});
  const cs='计算机科学与技术学院',grade='2024级',source='https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm';
  try{
    await run(browser,{college:cs,grade,source,label:'当前两项符合',scores:[row('必修','必修','80'),row('任选','任选','50')],details:[/1\s*\/\s*2/,/含不合格任选/,/2026-10-26/]});
    await run(browser,{college:cs,grade,source,dark:true,label:'待确认',scores:[row('必修','必修','80'),row('限选未出分','限选','',{pending:true})],details:[/待出分\s*1 门/,/已确认的成绩均合格/]});
    await run(browser,{college:cs,grade,source,label:'有条件未满足',scores:[row('必修','必修','80'),row('限选挂科','限选','50')],details:[/非任选考试成绩/,/1 门未通过/]});
    await run(browser,{college:cs,grade,source,dark:true,label:'有条件未满足',scores:[
      row('必修重修','必修','80',{examType:'重修'}),row('限选补考','限选','80',{examType:'补考'}),row('任选挂科','任选','50')
    ],details:[/3\s*\/\s*2/,/超过上限 1 门/]});
    await run(browser,{college:'机械动力工程学院',grade,label:'规则待确认',scores:[row('必修','必修','80')],details:[/未匹配到当前学院细则/,/正式条件请查看所在学院/]});
    await run(browser,{college:cs,grade:'2023级',label:'规则待确认',scores:[],details:[/暂无已确认成绩/,/未匹配到当前学院细则/]});
    await run(browser,{college:cs,grade,studentType:'',dark:true,label:'规则待确认',scores:[row('合成必修','必修','80')],details:[/未匹配到当前学院细则/,/已确认的成绩均合格/]});
    await run(browser,{college:cs,grade,studentType:'研究生',label:'规则待确认',scores:[row('合成必修','必修','0')],details:[/未匹配到当前学院细则/,/1 门未通过/]});
    await run(browser,{college:cs,grade,studentType:'非本科生',label:'规则待确认',scores:[row('合成课程','必修','80')],details:[/未匹配到当前学院细则/]});
    await run(browser,{college:cs,grade,source,dark:true,label:'待确认',scores:[row('合成缺课号','必修','80',{courseId:''})],details:[/课程信息待核对\s*1 门/]});
    console.log('真实成绩页十个政策场景通过；浅深、窄屏、官方链接、未知学院、未知/非本科类别及缺课号隔离通过。');
  }finally{await browser.close()}
})().catch(e=>{console.error(e); process.exitCode=1});
