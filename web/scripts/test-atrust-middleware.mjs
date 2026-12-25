/**
 * 网页版 aTrust 2.0 中间件与 client.js 回归测试：
 *  1. client.js 归一化裸 aTrust 域名与同源代理强制路由；
 *  2. atrust-middleware.mjs 完整 CAS + SMS MFA + mod=1 + /academic & /homepage 转发与多用户会话隔离。
 */
import assert from 'node:assert/strict';
import http from 'node:http';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { createATrustMiddleware, encryptCASPassword } from './atrust-middleware.mjs';

// 1. 验证 client.js（保持零 import，兼容 vm 沙箱）
const clientSource = readFileSync(new URL('../src/services/academic/client.js', import.meta.url), 'utf8')
  .replace(/^export /gm, '');
assert.equal(/^\s*import\s/m.test(clientSource), false, 'academic/client.js 必须保持零 import');

const fetchCalls = [];
const ctx = vm.createContext({
  location: new URL('https://better.example.com/login'),
  URL, URLSearchParams, FormData, TextDecoder, ArrayBuffer, Date, Blob,
  AbortSignal, setTimeout, clearTimeout,
  fetch: async (url, opts = {}) => {
    fetchCalls.push({ url: String(url), headers: opts.headers || {} });
    return new Response('<html>ok</html>', { status: 200, headers: { 'content-type': 'text/html' } });
  }
});
vm.runInContext(clientSource, ctx);

const atrustBase = vm.runInContext('ATRUST_BASE', ctx);
assert.equal(
  ctx.normalizeAcademicBase('jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn'),
  atrustBase
);
assert.equal(
  ctx.normalizeAcademicBase('https://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn/academic/'),
  atrustBase
);
assert.equal(
  ctx.normalizeAcademicBase('http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn/academic/'),
  atrustBase
);
assert.equal(ctx.isATrustBase(atrustBase), true);
ctx.setAcademicBase(atrustBase);
await ctx.request('showPersonalInfo.do');
assert.equal(fetchCalls.length, 1, 'aTrust 必须直接走同源代理，不得先尝试跨源直连');
assert.equal(fetchCalls[0].url, '/academic/showPersonalInfo.do');
assert.equal(fetchCalls[0].headers['x-betterhrbust-academic-base'], atrustBase);

// 2. 验证密码加密输出格式
const enc = encryptCASPassword('TestPass123', 'abcdef1234567890');
assert.ok(Buffer.from(enc, 'base64').length >= 80);

// 3. 启动 mock CAS / aTrust Portal / Academic 服务器并测试中间件全流程
let mfaPassed = false;
let sidActive = false;
let mod1Broken = false;
let portalLogoutCalled = false;

function listen(handler) {
  return new Promise((resolve) => {
    const srv = http.createServer(handler);
    srv.listen(0, '127.0.0.1', () => resolve({ srv, url: `http://127.0.0.1:${srv.address().port}` }));
  });
}

const cas = await listen((req, res) => {
  const u = new URL(req.url, 'http://127.0.0.1');
  if (u.pathname === '/authserver/login' && req.method === 'GET') {
    const svc = u.searchParams.get('service');
    if (mfaPassed) {
      res.writeHead(302, { Location: `${svc}&ticket=ST-web-1` });
      res.end();
      return;
    }
    res.writeHead(200, { 'Content-Type': 'text/html' });
    res.end('<form id="pwdFromId"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="e1"></form>');
    return;
  }
  if (u.pathname === '/authserver/login' && req.method === 'POST') {
    const svc = u.searchParams.get('service');
    res.writeHead(302, { Location: `/authserver/reAuthCheck/reAuthLoginView.do?service=${encodeURIComponent(svc)}` });
    res.end();
    return;
  }
  if (u.pathname === '/authserver/reAuthCheck/reAuthLoginView.do') {
    const svc = u.searchParams.get('service');
    res.writeHead(200, { 'Content-Type': 'text/html' });
    res.end(`<input id="username" value="139****0001"><script>var reAuthParams={"service":"${svc}","reAuthType":"3","isMultifactor":"true"};</script>`);
    return;
  }
  if (u.pathname === '/authserver/dynamicCode/getDynamicCodeByReauth.do') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ res: 'success', mobile: '139****0001', returnMessage: '已发送', codeTime: 120 }));
    return;
  }
  if (u.pathname === '/authserver/reAuthCheck/reAuthSubmit.do') {
    mfaPassed = true;
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ code: 'reAuth_success', msg: '认证成功' }));
    return;
  }
  res.writeHead(404);
  res.end();
});

let academicUrl = '';
const portal = await listen((req, res) => {
  const u = new URL(req.url, 'http://127.0.0.1');
  if (u.pathname === '/passport/v1/public/authConfig') {
    if (sidActive && u.searchParams.get('mod') !== '1') {
      mod1Broken = true;
      sidActive = false;
    }
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ code: 0, data: { csrfToken: 'csrf1', isLogin: sidActive ? 1 : 0 } }));
    return;
  }
  if (u.pathname === '/passport/v1/auth/cas') {
    sidActive = true;
    res.writeHead(302, {
      'Set-Cookie': ['sid=web-sid; Path=/', 'sid.sig=web-sig; Path=/'],
      Location: `/portal/shortcut.html?data=${encodeURIComponent(JSON.stringify({ ticket: 'env1' }))}`
    });
    res.end();
    return;
  }
  if (u.pathname === '/controller/v1/public/reportEnv') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ code: 0, message: 'OK' }));
    return;
  }
  if (u.pathname === '/passport/v1/auth/authCheck') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ code: 0, data: { onlineInfo: { isOnline: true } } }));
    return;
  }
  if (u.pathname === '/controller/v1/public/verify') {
    res.writeHead(302, { Location: `${academicUrl}/academic/?sdpAppCode=ok` });
    res.end();
    return;
  }
  if (u.pathname === '/passport/v1/auth/logout') {
    portalLogoutCalled = true;
    sidActive = false;
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ code: 0, message: 'OK' }));
    return;
  }
  res.writeHead(404);
  res.end();
});

const acad = await listen((req, res) => {
  const u = new URL(req.url, 'http://127.0.0.1');
  if (u.searchParams.get('sdpAppCode') === 'ok') {
    res.writeHead(302, {
      'Set-Cookie': 'sdp_user_token=web-tok-1; Path=/',
      Location: '/academic/'
    });
    res.end();
    return;
  }
  if (!String(req.headers.cookie || '').includes('sdp_user_token=web-tok-1')) {
    res.writeHead(302, { Location: `${portal.url}/controller/v1/public/verify?t=1` });
    res.end();
    return;
  }
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
  res.end(`PROXY_OK:${u.pathname}`);
});
academicUrl = acad.url;

const mw = createATrustMiddleware({
  portalOrigin: portal.url,
  casOrigin: cas.url,
  academicOrigin: acad.url
});
const app = await listen((req, res) => {
  mw(req, res, () => {
    res.writeHead(404);
    res.end('NOT_HANDLED');
  });
});

try {
  // 跨站 Origin 即使带 X-Requested-With 也必须返回 403
  for (const endpoint of ['/__atrust/login', '/__atrust/check', '/__atrust/logout']) {
    const rCsrf = await fetch(`${app.url}${endpoint}`, {
      method: 'POST',
      headers: {
        Origin: 'https://evil.example',
        'X-Requested-With': 'XMLHttpRequest',
        'Content-Type': 'application/json'
      },
      body: '{}'
    });
    assert.equal(rCsrf.status, 403, `${endpoint} 必须拒绝跨站 Origin`);
  }

  // 提交账号密码 -> need_mfa
  const r1 = await fetch(`${app.url}/__atrust/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
    body: JSON.stringify({ username: '20240001', password: 'pw' })
  });
  const sidCookie = (r1.headers.getSetCookie()[0] || '').split(';')[0];
  assert.ok(sidCookie.startsWith('bh_atrust_sid='));
  const d1 = await r1.json();
  assert.equal(d1.status, 'need_mfa');
  assert.equal(d1.maskedPhone, '139****0001');

  // 发短信 -> 验证短信 -> done
  const r2 = await fetch(`${app.url}/__atrust/sms/send`, {
    method: 'POST',
    headers: { Cookie: sidCookie, 'X-Requested-With': 'XMLHttpRequest' }
  });
  assert.equal((await r2.json()).cooldownSeconds, 120);

  const r3 = await fetch(`${app.url}/__atrust/sms/verify`, {
    method: 'POST',
    headers: { Cookie: sidCookie, 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
    body: JSON.stringify({ code: '123456' })
  });
  const d3 = await r3.json();
  assert.equal(d3.status, 'done');
  assert.equal(d3.connected, true);
  assert.equal(mod1Broken, false, '绝不能在 CAS 回调后遗漏 mod=1');

  // 携带会话访问 /academic 与 /homepage 均成功
  for (const p of ['/academic/showPersonalInfo.do', '/homepage/infoSingleArticle.do']) {
    const r = await fetch(`${app.url}${p}`, {
      headers: { Cookie: sidCookie, 'x-betterhrbust-academic-base': `${acad.url}/academic/` }
    });
    assert.equal(r.status, 200);
    assert.equal(await r.text(), `PROXY_OK:${p}`);
  }

  // 无 Cookie 的其他浏览器不能借用会话 -> 511 + VPN expired header
  const rOther = await fetch(`${app.url}/academic/showPersonalInfo.do`, {
    headers: { 'x-betterhrbust-academic-base': `${acad.url}/academic/` }
  });
  assert.equal(rOther.status, 511);
  assert.equal(rOther.headers.get('x-betterhrbust-vpn-expired'), '1');

  // 退出登录应尽力通知上游门户并销毁本地代理会话
  const rLogout = await fetch(`${app.url}/__atrust/logout`, {
    method: 'POST',
    headers: { Cookie: sidCookie, 'X-Requested-With': 'XMLHttpRequest' }
  });
  assert.equal(rLogout.status, 200);
  assert.equal(portalLogoutCalled, true, '退出登录应尽力调用上游门户 logout');
  const rAfter = await fetch(`${app.url}/academic/showPersonalInfo.do`, {
    headers: { Cookie: sidCookie, 'x-betterhrbust-academic-base': `${acad.url}/academic/` }
  });
  assert.equal(rAfter.status, 511);

  console.log('test-atrust-middleware: ALL PASSED');
} finally {
  app.srv.close();
  acad.srv.close();
  portal.srv.close();
  cas.srv.close();
}
