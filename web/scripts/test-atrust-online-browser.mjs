import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { createServer } from 'vite';
const require=createRequire(import.meta.url);
const { chromium }=require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const app=await createServer({configFile:new URL('../vite.config.mjs',import.meta.url).pathname,root:new URL('..',import.meta.url).pathname,server:{host:'127.0.0.1',port:0,strictPort:true}});
await app.listen();
const origin='http://127.0.0.1:'+app.httpServer.address().port;
const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined,args:['--no-sandbox','--disable-gpu']});
try {
 for(const width of [390,1280]) for(const theme of ['light','dark']){
  const page=await browser.newPage({viewport:{width,height:900},colorScheme:theme});
  let checks=0,captchas=0,hasToken=false;
  await page.addInitScript(mode=>localStorage.setItem('better_hrbust_theme',mode),theme);
  await page.route('**/*',async route=>{
   const u=new URL(route.request().url());
   if(u.origin!==origin)return route.abort();
   const json=body=>route.fulfill({contentType:'application/json',body:JSON.stringify(body)});
   if(u.pathname==='/__atrust/status')return json({supported:true,connected:hasToken,hasPortal:true,hasWebProxy:hasToken,username:'SYNTHETIC'});
   if(u.pathname==='/__atrust/check'){
    checks++;
    if(checks===1)return json({online:false,hasPortal:true,hasWebProxy:false});
    hasToken=true;
    return json({online:true,hasPortal:true,hasWebProxy:true,username:'SYNTHETIC'});
   }
   if(u.pathname.startsWith('/academic/')){
    if(u.pathname.endsWith('getCaptcha.do')){captchas++;return route.fulfill({contentType:'image/png',body:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jZAAAAABJRU5ErkJggg==','base64')});}
    return route.fulfill({contentType:'text/html',body:'<form action="j_acegi_security_check"><input name="j_captcha"></form>'});
   }
   return route.continue();
  });
  page.on('pageerror',error=>console.log('PAGE ERROR',error.message));
  page.on('console',msg=>{if(msg.type()==='error')console.log('CONSOLE',msg.text())});
  await page.goto(origin+'/login');

  await page.getByRole('button',{name:'校外 aTrust',exact:true}).click();
  await page.getByText('教务通道待连接',{exact:true}).waitFor();
  await page.getByRole('button',{name:'恢复教务通道'}).click();
  await page.getByText('教务通道尚未连接，请重试或重新认证',{exact:true}).waitFor();
  const before=captchas;
  await page.getByRole('button',{name:'恢复教务通道'}).click();
  await page.getByText('教务通道已连接',{exact:true}).waitFor();
  await page.getByRole('button',{name:'检查在线状态'}).waitFor();
  await page.waitForFunction(()=>document.querySelector('img[alt="验证码"]')?.complete);
  assert.equal(checks,2);
  assert.ok(captchas>before,'恢复后刷新教务验证码');
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'登录页不横向溢出');
  assert.equal(await page.getByRole('button',{name:/^(登录教务在线|重新认证 \/ 切换账号登录)$/}).count(),1,'教务登录仍需用户操作');
  await page.reload();
  await page.getByText('通票已保存',{exact:true}).waitFor();
  await page.getByRole('button',{name:'检查在线状态'}).waitFor();
  console.log('PASS',width,theme);
  await page.close();
 }
}finally{await browser.close();await app.close();}
