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
    headers: { Cookie: sidCookie, 'X-Requested-With': 'BetterHRBUST' }
  });
  assert.equal(rLogout.status, 200);
  assert.equal(portalLogoutCalled, true, '退出登录应尽力调用上游门户 logout');
  const rAfter = await fetch(`${app.url}/academic/showPersonalInfo.do`, {
    headers: { Cookie: sidCookie, 'x-betterhrbust-academic-base': `${acad.url}/academic/` }
  });
  assert.equal(rAfter.status, 511);

  // 4. 空加密盐必须 fail-closed 抛错
  assert.throws(() => encryptCASPassword('pw', ''), /加密盐/);
  assert.throws(() => encryptCASPassword('pw', '   '), /加密盐/);

  // 5. 缺少 Origin/Referer 且缺少 X-Requested-With 必须 403；Origin: null 必须 403
  const rNoCsrf = await fetch(`${app.url}/__atrust/check`, { method: 'POST', body: '{}' });
  assert.equal(rNoCsrf.status, 403, '缺少 Origin/Referer 且无 X-Requested-With 必须返回 403');
  const rNullOrigin = await fetch(`${app.url}/__atrust/check`, {
    method: 'POST',
    headers: { Origin: 'null' },
    body: '{}'
  });
  assert.equal(rNullOrigin.status, 403, 'Origin: null 必须返回 403');

  // 6. 路径边界：/academic-foo 绝不能被代理中间件拦截
  const rBoundary = await fetch(`${app.url}/academic-foo/bar`, {
    headers: { 'x-betterhrbust-academic-base': `${acad.url}/academic/` }
  });
  assert.equal(rBoundary.status, 404);
  assert.equal(await rBoundary.text(), 'NOT_HANDLED');

  // 7. 专项回归：nosniff + CSP sandbox、hop-by-hop 剥离、Cookie 白名单、captcha MIME 清洗、
  //    超限请求/响应体、HTTP 降级拦截、stale MFA 清理、authCheck isOnline=false、已认证会话保护
  let seenUpstreamCookie = '';
  let staleMfaMode = true;
  let onlineFlag = false;
  const hardAcad = await listen((req, res) => {
    const u = new URL(req.url, 'http://127.0.0.1');
    seenUpstreamCookie = String(req.headers.cookie || '');
    if (u.pathname === '/academic/svg.svg') {
      res.writeHead(200, {
        'Content-Type': 'image/svg+xml',
        Connection: 'X-Hop-Secret',
        'X-Hop-Secret': 'strip-me'
      });
      res.end('<svg xmlns="http://www.w3.org/2000/svg"></svg>');
      return;
    }
    if (u.pathname === '/academic/huge') {
      res.writeHead(200, { 'Content-Type': 'text/plain' });
      res.end('A'.repeat(2048));
      return;
    }
    if (u.pathname === '/academic/redir') {
      res.writeHead(302, { Location: 'http://jwzx.hrbust.edu.cn/homepage/index.do?k=1' });
      res.end();
      return;
    }
    if (u.pathname === '/academic/ok') {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end('<html>ok</html>');
      return;
    }
    res.writeHead(200, { 'Content-Type': 'text/html' });
    res.end('<html>default</html>');
  });
  const hardCas = await listen((req, res) => {
    const u = new URL(req.url, 'http://127.0.0.1');
    if (u.pathname === '/authserver/getCaptcha.htl') {
      res.writeHead(200, { 'Content-Type': 'text/html' });
      res.end('not-really-html');
      return;
    }
    if (u.pathname === '/authserver/login' && req.method === 'GET') {
      const svc = u.searchParams.get('service');
      res.writeHead(200, { 'Content-Type': 'text/html' });
      res.end(`<form id="pwdFromId"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="e1"></form>`);
      return;
    }
    if (u.pathname === '/authserver/login' && req.method === 'POST') {
      const svc = u.searchParams.get('service');
      if (staleMfaMode) {
        staleMfaMode = false;
        res.writeHead(302, { Location: `/authserver/reAuthCheck/reAuthLoginView.do?service=${encodeURIComponent(svc)}` });
        res.end();
        return;
      }
      if (u.searchParams.get('downgrade') === '1') {
        res.writeHead(302, { Location: 'http://auth.hrbust.edu.cn/authserver/login' });
        res.end();
        return;
      }
      res.writeHead(401, { 'Content-Type': 'text/html' });
      res.end('<div id="showErrorTip">密码错误</div>');
      return;
    }
    if (u.pathname === '/authserver/reAuthCheck/reAuthLoginView.do') {
      const svc = u.searchParams.get('service');
      res.writeHead(200, { 'Content-Type': 'text/html' });
      res.end(`<script>var reAuthParams={"service":"${svc}","reAuthType":"3","isMultifactor":"true"};</script>`);
      return;
    }
    res.writeHead(404);
    res.end();
  });
  const hardPortal = await listen((req, res) => {
    const u = new URL(req.url, 'http://127.0.0.1');
    if (u.pathname === '/passport/v1/public/authConfig') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ code: 0, data: { csrfToken: 'c1', isLogin: 1 } }));
      return;
    }
    if (u.pathname === '/passport/v1/auth/cas') {
      res.writeHead(302, {
        'Set-Cookie': ['sdp_user_token=htok; Path=/', 'sid=hsid; Path=/'],
        Location: '/portal/shortcut.html'
      });
      res.end();
      return;
    }
    if (u.pathname === '/passport/v1/auth/authCheck') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ code: 0, data: { onlineInfo: { isOnline: onlineFlag } } }));
      return;
    }
    res.writeHead(404);
    res.end();
  });

  const hardMw = createATrustMiddleware({
    portalOrigin: hardPortal.url,
    casOrigin: hardCas.url,
    academicOrigin: hardAcad.url,
    maxSessions: 1,
    maxUnauthPerIP: 1,
    maxUnauthSessions: 1,
    maxProxyBodyBytes: 1024
  });
  const hardApp = await listen((req, res) => hardMw(req, res, () => { res.writeHead(404); res.end(); }));
  try {
    // 7a. captcha 非图片 MIME 被清洗为 image/png
    const rc = await fetch(`${hardApp.url}/__atrust/captcha`);
    assert.equal(rc.status, 200);
    const hardSid = (rc.headers.getSetCookie()[0] || '').split(';')[0];
    const rcData = await rc.json();
    assert.ok(rcData.captchaDataUrl.startsWith('data:image/png;base64,'));

    // 7b. 第一轮登录触发 need_mfa，第二轮登录失败必须清空 stale s.mfa，随后 sms/send 必须返回 400
    const rm1 = await fetch(`${hardApp.url}/__atrust/login`, {
      method: 'POST',
      headers: { Cookie: hardSid, 'Content-Type': 'application/json', 'X-Requested-With': 'BetterHRBUST' },
      body: JSON.stringify({ username: 'userA', password: 'pw' })
    });
    assert.equal((await rm1.json()).status, 'need_mfa');
    const rm2 = await fetch(`${hardApp.url}/__atrust/login`, {
      method: 'POST',
      headers: { Cookie: hardSid, 'Content-Type': 'application/json', 'X-Requested-With': 'BetterHRBUST' },
      body: JSON.stringify({ username: 'userB', password: 'wrong' })
    });
    assert.equal(rm2.status, 401);
    const rSmsAfter = await fetch(`${hardApp.url}/__atrust/sms/send`, {
      method: 'POST',
      headers: { Cookie: hardSid, 'X-Requested-With': 'BetterHRBUST' }
    });
    assert.equal(rSmsAfter.status, 400, '新一轮登录开始时必须清空上一轮 MFA 状态');

    // 7c. 测试 HTTP 降级重定向被拒绝（用单独的 authCheck onlineFlag=false 也一并验证）
    const hardCasDowngrade = await listen((req, res) => {
      const u = new URL(req.url, 'http://127.0.0.1');
      if (u.pathname === '/authserver/login' && req.method === 'GET') {
        res.writeHead(200, { 'Content-Type': 'text/html' });
        res.end('<form id="pwdFromId"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="e1"></form>');
        return;
      }
      if (u.pathname === '/authserver/login' && req.method === 'POST') {
        res.writeHead(302, { Location: 'http://auth.hrbust.edu.cn/authserver/login' });
        res.end();
        return;
      }
      res.writeHead(404);
      res.end();
    });
    const downMw = createATrustMiddleware({ portalOrigin: hardPortal.url, casOrigin: hardCasDowngrade.url, academicOrigin: hardAcad.url });
    const downApp = await listen((req, res) => downMw(req, res, () => { res.writeHead(404); res.end(); }));
    try {
      const rd = await fetch(`${downApp.url}/__atrust/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'BetterHRBUST' },
        body: JSON.stringify({ username: 'u', password: 'p' })
      });
      assert.equal((await rd.json()).status, 'fallback_browser', 'HTTP 降级重定向必须被阻断');
    } finally {
      downApp.srv.close();
      hardCasDowngrade.srv.close();
    }

    // 7d. authCheck 返回 isOnline: false 必须失败 (502)
    const offlineCas = await listen((req, res) => {
      const u = new URL(req.url, 'http://127.0.0.1');
      if (u.pathname === '/authserver/login' && req.method === 'GET') {
        res.writeHead(200, { 'Content-Type': 'text/html' });
        res.end('<form id="pwdFromId"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="e1"></form>');
        return;
      }
      if (u.pathname === '/authserver/login' && req.method === 'POST') {
        const svc = u.searchParams.get('service');
        res.writeHead(302, { Location: `${svc}&ticket=ST-off` });
        res.end();
        return;
      }
      res.writeHead(404);
      res.end();
    });
    const offMw = createATrustMiddleware({
      portalOrigin: hardPortal.url,
      casOrigin: offlineCas.url,
      academicOrigin: hardAcad.url,
      maxSessions: 1,
      maxProxyBodyBytes: 1024
    });
    const offApp = await listen((req, res) => offMw(req, res, () => { res.writeHead(404); res.end(); }));
    try {
      const ro = await fetch(`${offApp.url}/__atrust/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'BetterHRBUST' },
        body: JSON.stringify({ username: 'u', password: 'p' })
      });
      assert.equal(ro.status, 502, 'authCheck isOnline=false 必须返回失败');

      // 登录成功后测试安全响应头、hop-by-hop 剥离、Cookie 隔离、超限 413/502、已认证会话不被 captcha 驱逐
      onlineFlag = true;
      const rOkLogin = await fetch(`${offApp.url}/__atrust/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'BetterHRBUST' },
        body: JSON.stringify({ username: 'u', password: 'p' })
      });
      assert.equal(rOkLogin.status, 200);
      const authSid = (rOkLogin.headers.getSetCookie()[0] || '').split(';')[0];

      // 未认证 captcha 请求在容量满时不得驱逐已认证会话 -> 返回 429
      const rCapFull = await fetch(`${offApp.url}/__atrust/captcha`);
      assert.equal(rCapFull.status, 429);

      // SVG 响应：nosniff + CSP sandbox + X-Frame-Options + 剥离 hop-by-hop + 不泄露无关 Cookie
      const rSvg = await fetch(`${offApp.url}/academic/svg.svg`, {
        headers: {
          Cookie: `${authSid}; bh_admin_token=secret-jwt; JSESSIONID=acad-j1`,
          'x-betterhrbust-academic-base': `${hardAcad.url}/academic/`
        }
      });
      assert.equal(rSvg.status, 200);
      assert.equal(rSvg.headers.get('x-content-type-options'), 'nosniff');
      assert.equal(rSvg.headers.get('content-security-policy'), 'sandbox allow-forms');
      assert.equal(rSvg.headers.get('x-frame-options'), 'DENY');
      assert.equal(rSvg.headers.get('x-hop-secret'), null);
      assert.ok(!seenUpstreamCookie.includes('bh_admin_token'));
      assert.ok(!seenUpstreamCookie.includes('bh_atrust_sid'));
      assert.ok(seenUpstreamCookie.includes('JSESSIONID=acad-j1'));
      assert.ok(seenUpstreamCookie.includes('sdp_user_token=htok'));

      // 跨前缀 Location 改写
      const rRedir = await fetch(`${offApp.url}/academic/redir`, {
        redirect: 'manual',
        headers: { Cookie: authSid, 'x-betterhrbust-academic-base': `${hardAcad.url}/academic/` }
      });
      assert.equal(rRedir.headers.get('location'), '/homepage/index.do?k=1');

      // 超限请求体 -> 413
      const rReqBig = await fetch(`${offApp.url}/academic/ok`, {
        method: 'POST',
        headers: { Cookie: authSid, 'x-betterhrbust-academic-base': `${hardAcad.url}/academic/` },
        body: 'X'.repeat(2048)
      });
      assert.equal(rReqBig.status, 413);

      // 超限上游响应体 -> 502
      const rResBig = await fetch(`${offApp.url}/academic/huge`, {
        headers: { Cookie: authSid, 'x-betterhrbust-academic-base': `${hardAcad.url}/academic/` }
      });
      assert.equal(rResBig.status, 502);
    } finally {
      offApp.srv.close();
      offlineCas.srv.close();
    }
  } finally {
    hardApp.srv.close();
    hardAcad.srv.close();
    hardPortal.srv.close();
    hardCas.srv.close();
  }

  console.log('test-atrust-middleware: ALL PASSED');
} finally {
  app.srv.close();
  acad.srv.close();
  portal.srv.close();
  cas.srv.close();
}
