import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../src/services/academic/client.js', import.meta.url), 'utf8')
  .replace(/^export /gm, '');
const calls = [];
const pageFetch = async (url, options) => {
  calls.push({ url, options });
  return new Response('<html><script>const failureLabel="验证码错误";</script>authenticated course page</html>', {
    status: 200, headers: { 'content-type': 'text/html' }
  });
};
const context = vm.createContext({
  location: new URL('http://jwzx.hrbust.edu.cn/academic/student/currcourse/currcourse.jsdo'),
  unsafeWindow: { fetch: pageFetch },
  fetch: () => { throw new Error('Sandbox fetch must not be used'); },
  GM_xmlhttpRequest: () => { throw new Error('HTTP must not use extension transport'); },
  URL, URLSearchParams, FormData, TextDecoder, ArrayBuffer, Date,
  AbortSignal, AbortController, setTimeout, clearTimeout
});
vm.runInContext(source, context);
const loginLabels = '<label>教务密码</label><label>安全验证码</label>';
assert.equal(context.parseLoginFailureReason(loginLabels + '<p>用户名或密码错误</p>'), '学号或密码错误');
assert.equal(context.parseLoginFailureReason(loginLabels + '<p>badCredentials</p>'), '学号或密码错误');
assert.equal(context.parseLoginFailureReason(loginLabels + '<p>用户不存在</p>'), '该学号不存在');
assert.equal(context.parseLoginFailureReason(loginLabels + '<p>验证码已过期</p>'), '验证码错误或已过期，请刷新重试');
assert.equal(context.parseLoginFailureReason(loginLabels + '<script>const msg="验证码错误";</script>'), '登录失败，请检查学号与密码');

await context.request('student/currcourse/currcourse.jsdo');
assert.equal(calls[0].url, 'http://jwzx.hrbust.edu.cn/academic/student/currcourse/currcourse.jsdo');
assert.equal(calls[0].options.credentials, 'include');
assert.equal((await context.postLogin('test', 'test', '0000')).success, true);
assert.equal(calls[1].options.method, 'POST');
assert.equal(calls[1].options.body.get('j_captcha'), '0000');
assert.equal(calls.length, 2);

context.unsafeWindow.fetch = async () => { throw new Error('network failure'); };
// A separate context captures the failing fetch when the module initializes.
const failure = vm.createContext({ ...context, unsafeWindow: {
  fetch: async () => { throw new Error('network failure'); }
} });
vm.runInContext(source, failure);
await assert.rejects(failure.postLogin('test', 'test', '0000'), /network failure/);
assert.equal(calls.length, 2, 'A failed login must not be replayed through another transport');

const redirectCalls = [];
let authenticated = true;
const redirected = vm.createContext({ ...context, unsafeWindow: { fetch: async (url, options) => {
  redirectCalls.push({ url, options });
  if (options.method === 'POST') return { type: 'opaqueredirect' };
  return new Response(authenticated ? '<html>course page</html>' :
    '<form action="j_acegi_security_check"><input name="j_captcha"></form>', { status: 200 });
} } });
vm.runInContext(source, redirected);
assert.equal((await redirected.postLogin('test', 'test', '0000')).success, true);
assert.equal(redirectCalls[0].options.redirect, 'manual');
assert.equal(redirectCalls[1].options.method, 'GET');
assert.equal(redirectCalls[1].url, 'http://jwzx.hrbust.edu.cn/academic/showPersonalInfo.do');
authenticated = false;
assert.equal((await redirected.postLogin('test', 'test', '0000')).success, false);
const evaluation = await redirected.request('eva/index/save.jsdo', { method: 'POST', body: 'rating=3', checkAuth: false });
assert.equal(evaluation.status, 202);
assert.equal(evaluation.html, '');
assert.equal(redirectCalls.filter(call => call.options.method === 'POST').length, 3);
assert.equal(redirected.isLoginPage('<script>var captcha="getCaptcha.do";</script><table>course</table>'), false);
for (const status of [401, 403, 503]) {
  const unavailable = vm.createContext({ ...context, unsafeWindow: {
    fetch: async () => new Response('unavailable', { status })
  } });
  vm.runInContext(source, unavailable);
  await assert.rejects(unavailable.request('showPersonalInfo.do'), error => !!error.isSessionExpired === (status === 401));
}
console.log('PASS: HTTP origin, shared cookies, GET/POST, no replay, manual redirect, login validation, pending evaluation');

// A successful 302 logout can be followed by another 302 on the protected profile page.
// The real browser must not follow either HTTPS target, and a profile redirect alone
// cannot authorize submitting a second account's credentials.
for (const sessionEnded of [false, true]) {
  const logoutCalls = [];
  const logoutContext = vm.createContext({ ...context, unsafeWindow: { fetch: async (url, options) => {
    logoutCalls.push({ url, redirect: options.redirect });
    const pathname = new URL(url).pathname;
    if (pathname.endsWith('/logout_security_check') || pathname.endsWith('/showPersonalInfo.do')) return { type: 'opaqueredirect' };
    if (pathname.endsWith('/currcourse.jsdo')) return sessionEnded
      ? { type: 'opaqueredirect' }
      : new Response('<script>var studentid="101";</script>', { status: 200 });
    if (pathname.endsWith('/login.jsp')) return new Response('<form action="j_acegi_security_check"><input name="j_captcha"></form>', { status: 200 });
    throw new Error(`unexpected HTTP path: ${pathname}`);
  } } });
  vm.runInContext(source, logoutContext);
  if (sessionEnded) await logoutContext.postLogout();
  else await assert.rejects(logoutContext.postLogout(), /旧账号会话尚未结束/);
  assert.equal(logoutCalls[0].redirect, 'manual');
  assert.equal(logoutCalls[1].redirect, 'manual');
  assert.match(logoutCalls[2].url, /currcourse\.jsdo$/);
  assert.ok(logoutCalls.every(call => call.url.startsWith('http://jwzx.hrbust.edu.cn/')));
}
console.log('PASS: logout profile redirect checked against independent HTTP protected context');

const { describeLoginFailure } = await import('../../tools/probe/lib/auth.mjs');
assert.equal(describeLoginFailure(loginLabels + '<p>用户名或密码错误</p>'), '学号或密码错误');
assert.equal(describeLoginFailure(loginLabels + '<p>验证码已过期</p>'), '验证码错误或已过期');
assert.equal(describeLoginFailure(loginLabels + '<script>const msg="验证码错误";</script>'), '登录失败，请检查学号与密码');

const { isLoginPage: probeIsLoginPage } = await import('../../tools/probe/lib/auth.mjs');
assert.equal(probeIsLoginPage('<script>const url="getCaptcha.do";</script><p>已登录</p>'),false);
assert.equal(probeIsLoginPage('<form action="j_acegi_security_check"><input name="j_captcha"></form>'),true);

const { verifySession } = await import('../../tools/probe/lib/auth.mjs');
const probeResponses = {
  'student/currcourse/currcourse.jsdo': { ok: false, status: 403, text: 'Forbidden' },
  'student/studentinfo/studentInfoModifyIndex.do': { ok: true, text: '<input type="hidden" value="12345" name="stuUserId">' },
  'manager/score/studentOwnScore.do': { ok: true, text: '<select name="year"><option value="46" selected>2026</option></select><select name="term"><option selected value="2">秋</option></select>' }
};
const proof = await verifySession({ get: async path => probeResponses[path] });
assert.deepEqual([proof.loggedIn, proof.studentId, proof.year, proof.term], [true, '12345', '46', '2']);

const utf8Body = new TextEncoder().encode('毕业总学分：160');
assert.equal(await context.decodeResponse(utf8Body.buffer, 'text/html; charset=utf-8', 'gbk'), '毕业总学分：160');
// 某些旧服务错误声明UTF-8；严格解码失败后仍保留GBK回退。
const gbkBody = Uint8Array.of(0xd6,0xd0,0xce,0xc4);
assert.equal(await context.decodeResponse(gbkBody.buffer, 'text/html; charset=utf-8', 'gbk'), '中文');
