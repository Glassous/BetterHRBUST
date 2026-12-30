// Usage: node tools/test-ios-feedback-receipt.mjs /path/to/compiled/FeedbackReceiptChecks
import assert from 'node:assert/strict';
import http from 'node:http';
import {spawn} from 'node:child_process';
const paths=[];
const errors=[];
const ok={code:0,data:{id:' sample-receipt ',createdAt:'2030-01-10T08:09:10.123+08:00'}};
const srv=http.createServer(async(req,res)=>{
 const route=req.url.slice(1);paths.push(route);
 try {
   assert.equal(req.method,'POST');assert.equal(req.headers.cookie,undefined);
   assert.equal(req.headers.authorization,undefined);
   let bytes='';for await(const c of req)bytes+=c.toString('utf8');
   const p=JSON.parse(bytes);assert.deepEqual(Object.keys(p).sort(),['anonymous','contact','content','signature']);
   if(route==='named'){assert.equal(p.signature,'示例署名');assert.equal(p.anonymous,false);}
   else {assert.equal(p.signature,'');assert.equal(p.contact,'示例联系渠道');assert.equal(p.anonymous,true);}
   if(route==='dropped'){req.socket.destroy();return;}
   if(route==='redirect'){res.writeHead(307,{Location:'/must-not-receive'});res.end();return;}
   if(route==='html'){res.end('<html>not a receipt</html>');return;}
   const body={'missing-id':{code:0,data:{...ok.data,id:' '}},
      'missing-time':{code:0,data:{id:ok.data.id}},'bad-time':{code:0,data:{...ok.data,createdAt:'刚刚'}},
      'impossible-date':{code:0,data:{...ok.data,createdAt:'2030-02-31T08:09:10Z'}},
      'rejected':{code:17,message:'示例：正文太短'}}[route] || ok;
   res.writeHead(route==='500'?500:route==='rejected'?422:200,{'Content-Type':'application/json'});
   res.end(JSON.stringify(body));
 }catch(e){errors.push(String(e));res.writeHead(500);res.end();}
});
await new Promise(r=>srv.listen(0,'127.0.0.1',r));
try{
 const child=spawn(process.argv[2],['http://127.0.0.1:'+srv.address().port],{stdio:'inherit'});
 const code=await new Promise((resolve,reject)=>{child.on('error',reject);child.on('close',resolve)});
 assert.equal(code,0);assert.deepEqual(errors,[]);
 assert.deepEqual(paths,['valid','named','500','html','missing-id','missing-time','bad-time','impossible-date','redirect','dropped','rejected']);
 console.log('Exactly 11 requests reached the loopback server; no Cookie, Authorization or redirected delivery.');
}finally{await new Promise(r=>srv.close(r));}
