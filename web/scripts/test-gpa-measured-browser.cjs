// npm run build:userscript, then node scripts/test-gpa-measured-browser.cjs
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const script = fs.readFileSync(path.join(__dirname,'../dist-userscript/better-hrbust.user.js'),'utf8');
const row = (name, score, year, term, credit, pending=false) => ({courseName:name,courseId:name,property:'必修',score,year,term,credit,pending,passed:!pending && Number(score)>=60});
async function setup(browser, scores, dark=false) {
  const page = await browser.newPage({ viewport:{width:1440,height:950}, colorScheme:dark?'dark':'light' });
  const errors=[], calls=[];
  page.on('pageerror',e=>errors.push(e.message));
  const entry='http://jwzx.hrbust.edu.cn/academic/student/currcourse/currcourse.jsdo';
  await page.route('**/*',route=>{
    if (route.request().isNavigationRequest() && route.request().url()===entry) return route.fulfill({contentType:'text/html',body:'<html><body></body></html>'});
    calls.push(route.request().url());return route.abort();
  });
  await page.goto(entry);
  await page.evaluate(scores=>{
    const put=(k,v)=>localStorage.setItem('better_hrbust_'+k,JSON.stringify(v));
    const d=new Date(), date=[d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');
    put('has_session',true);
    put('cache_sync_meta',{lastSyncDate:date,lastSyncAt:d.getTime()});
    put('cached_profile',{studentNumber:'fixture',internalId:'100001',realName:'示例'});
    put('cache_scores',scores);
  },scores);
  await page.addScriptTag({content:script});
  return {page,errors,calls};
}
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH});
  try{
    for(const dark of [false,true]){
      const {page,calls,errors}=await setup(browser,[
        row('真实零分课','0','2024','春',3),
        row('出分优秀课','90','2024','秋',3),
        row('当前待出分','', '2026','秋',8,true),
        row('同课程待重修','缓考','2024','秋',1,true)
      ],dark);
      await page.getByRole('button',{name:'成绩与GPA分析',exact:true}).click();
      const chart=page.locator('svg').filter({has:page.locator('g[aria-label="2024 春 GPA 0.00"]')});
      await chart.waitFor();
      assert.equal(await chart.locator('g[aria-label="2026 秋 GPA 0.00"]').count(),0);
      assert.equal(await chart.locator('g[aria-label="2024 春 GPA 0.00"] circle').first().getAttribute('cy'),'144');
      assert.ok(await chart.getByText('0.0',{exact:true}).count());
      const report=page.getByRole('region',{name:'课程成绩表'});
      await report.getByText('待出分',{exact:true}).waitFor();
      await page.getByRole('button',{name:'待出分',exact:true}).click();
      assert.equal(await report.getByText('真实零分课',{exact:true}).count(),0);
      await page.getByRole('button',{name:'未通过',exact:true}).click();
      assert.equal(await report.getByText('当前待出分',{exact:true}).count(),0);
      await report.getByText('真实零分课',{exact:true}).first().waitFor();
      await page.setViewportSize({width:390,height:844}); await page.waitForTimeout(500);
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
      assert.deepEqual(errors,[]);
      assert.deepEqual(calls,[]);
      await page.close();
    }
    const {page}=await setup(browser,[row('待出分课程','','2026','秋',4,true)]);
    await page.getByRole('button',{name:'成绩与GPA分析',exact:true}).click();
    await page.getByText('暂无可计算绩点的学期成绩',{exact:true}).waitFor();
    await page.getByText('暂无已出分的必修成绩',{exact:true}).waitFor();
    await page.getByRole('button',{name:'概览',exact:true}).click();
    await page.getByText('暂无可计算绩点的必修成绩',{exact:true}).waitFor();
    await page.close();
    console.log('浅/深主题真实成绩页：0 绩点真实落在零轴、待出分不生成点位、待出分筛选、真挂科筛选、390px、空数据与概览显示通过。');
  }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
