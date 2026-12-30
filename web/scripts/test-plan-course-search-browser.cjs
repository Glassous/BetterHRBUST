// Build first. All records are synthetic; no school or model service is contacted.
const {test} = require('node:test');
const assert = require('node:assert/strict'), fs = require('node:fs/promises');
const path = require('node:path');
const {chromium} = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const web = path.resolve(__dirname,'..');
const origin = 'https://plan-search.fixture.test';
const mime={'.html':'text/html','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.json':'application/json'};
async function data(ctx) {
 const fixture=JSON.parse(await fs.readFile(path.join(web,'../shared/parity/scenarios/plan-search.json'),'utf8'));
 await ctx.addInitScript(({groups})=>{
  localStorage.setItem('better_hrbust_has_session','true');
  localStorage.setItem('better_hrbust_cache_sync_meta', JSON.stringify({lastSyncDate:new Date().toLocaleDateString('en-CA')}));
  localStorage.setItem('better_hrbust_cache_program_plan',JSON.stringify({groups,totalRequiredCredits:155}));
  localStorage.setItem('better_hrbust_cache_scores',JSON.stringify([{courseId:'CS207',courseName:'数据库原理',property:'必修',credit:3,score:'85',passed:true}]));
 },fixture);
}
test('实际培养方案输入课程名或课号，清除恢复，筛选不改总要求',async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH || undefined});
 try {
 for(const [width,scheme] of [[320,'light'],[390,'dark'],[1280,'dark'],[1280,'light']]) {
 const ctx=await browser.newContext({colorScheme:scheme,viewport:{width,height:900},reducedMotion:'reduce',serviceWorkers:'block'});
 await data(ctx); const errors=[];const outbound=[];
 await ctx.route('**/*',async route=>{
  const u=new URL(route.request().url()); if(u.origin!==origin){outbound.push(u.origin);return route.abort();}
  const f=u.pathname==='/program'?'index.html':u.pathname.slice(1);
  try {return await route.fulfill({body:await fs.readFile(path.join(web,'dist',f)),contentType:mime[path.extname(f)]||'application/octet-stream'});}
  catch {return route.fulfill({status:404,body:'fixture'});}
 });
 const page=await ctx.newPage();page.on('pageerror',e=>errors.push(e.message));await page.goto(origin+'/program');
 const field=page.getByRole('searchbox',{name:'搜索课组、课程名或课程号'}),box=page.getByRole('region',{name:'查询培养方案课程'});
 await field.fill('数据库原理');await box.getByText('找到 2 个课组',{exact:true}).waitFor();
 assert.equal(await box.getByText('数据库原理',{exact:true}).count(),2);
 assert.equal(await box.getByText('数据库实验',{exact:true}).count(),0);
 await field.fill(' cS207 ');await box.getByText('cs207L',{exact:true}).waitFor();assert.equal(await box.getByText('操作系统',{exact:true}).count(),0);
 await page.getByText('/ 155 学分',{exact:true}).waitFor();
 assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 if(process.env.BTH_PLAN_AUDIT) await page.screenshot({path:path.join(process.env.BTH_PLAN_AUDIT,'plan-search-'+width+'-'+scheme+'.png')});
 await field.fill('不存在');await box.getByText('没有匹配的课组或课程').waitFor();await box.getByRole('button',{name:'清除搜索'}).click();
 assert.equal(await field.inputValue(),'');await page.getByRole('button',{name:/查看课组内课程/}).first().waitFor();
 await field.fill('任选');await box.getByText('课组未列课程').waitFor();await field.press('Escape');assert.equal(await field.inputValue(),'');
 assert.deepEqual(errors,[]);assert.deepEqual(outbound,[]);await ctx.close();
 }
 }finally {await browser.close();}
});
test('在实际 Web 工具集按课号查询，数字仍是全方案，返回匹配课号',async()=>{
 const {createServer}=await import('vite');
 const server=await createServer({root:web,configFile:path.join(web,'vite.config.mjs'),cacheDir:path.join(process.env.TMPDIR||require('node:os').tmpdir(),'bth-plan-lookup-vite'),server:{host:'127.0.0.1',port:0,hmr:false},logLevel:'error'});
 let browser;
 try {
 await server.listen(); const base=server.resolvedUrls.local[0];
 browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined});const ctx=await browser.newContext({serviceWorkers:'block'});await data(ctx);
 await ctx.route('**/*',route=>{const u=new URL(route.request().url());return u.origin===new URL(base).origin && !/^\/(?:academic|api|homepage|atrust)(?:\/|$)/.test(u.pathname)?route.continue():route.abort()});
 const page=await ctx.newPage();await page.goto(base+'program');await page.getByRole('searchbox').waitFor();
 const result=await page.evaluate(async()=>{
  const {buildToolset}=await import('/src/services/ai/tools.js'); const tool=buildToolset();
  return ['',' cs207 ','不存在'].map(group=>tool.invoke('query_plan',{group}).data);
 });
 const [all,match,empty]=result;
 assert.equal(all.requiredTotal,155);assert.equal(match.requiredTotal,155);assert.equal(empty.requiredTotal,155);
 assert.equal(match.earnedTotal,all.earnedTotal);assert.equal(match.completionPercent,all.completionPercent);
 assert.deepEqual(match.groups.flatMap(g=>g.courses.map(c=>c.code)),['CS207','cs207L']);
 assert.equal(empty.total,0); assert.equal(all.groups[0].courses,undefined);
 } finally {if(browser)await browser.close();await server.close();}
});
