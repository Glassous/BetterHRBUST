import assert from 'node:assert/strict';
import http from 'node:http';
import { createATrustMiddleware } from './atrust-middleware.mjs';

async function listen(fn) {
  const server = http.createServer(fn);
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  return {server,url:'http://127.0.0.1:'+server.address().port};
}
const cases = [
  {name:'portal only',cookie:'',login:false,online:false},
  {name:'wrong path',cookie:'sdp_user_token=synthetic; Path=/private',login:false,online:false},
  {name:'secure cookie on HTTP',cookie:'sdp_user_token=synthetic; Secure; Path=/',login:false,online:false},
  {name:'valid token',cookie:'sdp_user_token=synthetic; Path=/',login:true,online:true},
  {name:'token rejected',cookie:'sdp_user_token=synthetic; Path=/',login:true,online:false,afterStatus:403},
  {name:'upstream outage',cookie:'sdp_user_token=synthetic; Path=/',login:true,online:false,afterStatus:500,error:true},
  {name:'token works without portal',cookie:'sdp_user_token=synthetic; Path=/',login:true,online:true,portalOffline:true},
  {name:'portal can renew',cookie:'',login:false,online:true,renew:true},
  {name:'official landing redirect',cookie:'sdp_user_token=synthetic; Path=/',login:true,online:true,afterRedirect:'http://jwzx.hrbust.edu.cn/academic/index.jsp'},
  {name:'unrelated redirect',cookie:'sdp_user_token=synthetic; Path=/',login:true,online:false,afterRedirect:'https://example.invalid/'},
  {name:'javascript verification renewal',cookie:'',login:true,online:true,jsVerify:true},
  {name:'portal outage without token',cookie:'',login:false,online:false,portalFailure:true,error:true,skipProbe:true},
  {name:'portal outage with usable token',cookie:'sdp_user_token=synthetic; Path=/',login:true,online:true,portalFailure:true},
];
const failures=[];
for(const tc of cases) {
 let portalOnline=true, cookie=tc.cookie, code=200, visits=0, redirect='', academicURL='', portalCode=200;
 const cas=await listen((req,res)=>{
  const u=new URL(req.url,'http://127.0.0.1');
  if(u.pathname==='/authserver/login'&&req.method==='GET') return res.end('<form id="pwdFromId"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="synthetic"></form>');
  if(u.pathname==='/authserver/login'&&req.method==='POST') {res.writeHead(302,{Location:u.searchParams.get('service')+'&ticket=SYNTHETIC'});return res.end()}
  res.writeHead(404);res.end();
 });
 const portal=await listen((req,res)=>{
  const u=new URL(req.url,'http://127.0.0.1');
  if(u.pathname==='/passport/v1/public/authConfig'){res.writeHead(portalCode);return res.end(JSON.stringify({code:0,data:{csrfToken:'synthetic',isLogin:portalOnline}}))}
  if(u.pathname==='/passport/v1/auth/cas') {res.writeHead(200,{'Set-Cookie':['sid=synthetic; Path=/','sid.sig=synthetic; Path=/']});return res.end()}
  if(u.pathname==='/controller/v1/public/verify'){res.writeHead(302,{Location:academicURL+'/academic/?renew=1'});return res.end()}
  if(u.pathname==='/passport/v1/auth/authCheck') return res.end(JSON.stringify({code:0,data:{onlineInfo:{isOnline:true}}}));
  res.writeHead(404);res.end();
 });
 const acad=await listen((req,res)=>{
  visits++;
  if(redirect){res.writeHead(302,{Location:redirect});return res.end()}
  if(tc.jsVerify){
    if(!new URL(req.url,'http://127.0.0.1').searchParams.has('renew')&&!String(req.headers.cookie||'').includes('sdp_user_token=')){
      return res.end('<script>var locationUrl = "'+portal.url+'/controller/v1/public/verify";</script>');
    }
    cookie='sdp_user_token=synthetic-renewed; Path=/';
  }
  if(cookie)res.setHeader('Set-Cookie',cookie);
  res.writeHead(code,{'Content-Type':'text/html'});res.end('<html>synthetic academic page</html>');
 });
 academicURL=acad.url;
 const mw=createATrustMiddleware({portalOrigin:portal.url,casOrigin:cas.url,academicOrigin:acad.url});
 const app=await listen((req,res)=>mw(req,res,()=>{res.writeHead(404);res.end()}));
 try{
  const login=await fetch(app.url+'/__atrust/login',{method:'POST',headers:{'X-Requested-With':'XMLHttpRequest','Content-Type':'application/json'},body:JSON.stringify({username:'SYNTHETIC',password:'synthetic-password'})});
  const sid=(login.headers.getSetCookie()[0]||'').split(';')[0];
  const loginBody=await login.json();
  const request=async(path,method='GET')=>{const r=await fetch(app.url+path,{method,headers:{Cookie:sid,'X-Requested-With':'XMLHttpRequest'}});return {code:r.status,body:await r.json()}};
  // Run the entire sequence even if login misreported, so baseline captures all failure modes.
  const initial=await request('/__atrust/status');
  if(tc.afterStatus)code=tc.afterStatus;
  if(tc.afterRedirect)redirect=tc.afterRedirect;
  if(tc.portalOffline)portalOnline=false;
  if(tc.portalFailure)portalCode=503;
  if(tc.renew)cookie='sdp_user_token=renewed; Path=/';
  const before=visits;
  const checked=await request('/__atrust/check','POST');
  const after=await request('/__atrust/status');
  assert.equal(loginBody.status==='done',tc.login,'login result');
  assert.equal(initial.body.connected,tc.login,'local status');
  if(!tc.skipProbe)assert.ok(visits>before,'explicit check must probe the academic endpoint');
  assert.equal(checked.code,tc.error?502:200,'check HTTP status');
  if(!tc.error){
   assert.equal(checked.body.online,tc.online,'online check');
   assert.equal(checked.body.hasWebProxy,tc.online,'verified proxy');
   assert.equal(after.body.connected,tc.online,'status after check');
  }
  console.log('PASS',tc.name);
 }catch(e){failures.push(tc.name);console.error('FAIL',tc.name,e.message)}
 finally{for(const s of [app,acad,portal,cas]){s.server.closeAllConnections();await new Promise(resolve=>s.server.close(resolve));}}
}
assert.deepEqual(failures,[]);
console.log('aTrust online proof: 13 cases passed');
