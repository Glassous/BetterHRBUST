/**
 * Vite dev / preview 本地 aTrust 2.0 无客户端（WebProxy）认证与反代中间件。
 *
 * 仅用于网页版（不含油猴）：
 *   - 严格域名白名单（atrust.hrbust.edu.cn / auth.hrbust.edu.cn / jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080）；
 *   - 统一身份认证全程直连 HTTPS（https://auth.hrbust.edu.cn），避免密码盐与短信码经过明文 :1080；
 *   - 按浏览器独立随机 HttpOnly Cookie（bh_atrust_sid）隔离各自的上游网关 CookieJar；
 *   - 支持图片验证码、短信二次验证（reAuthType=3）、authConfig?mod=1、reportEnv、authCheck 与 /verify 自动续签。
 */
import crypto from 'node:crypto';
import net from 'node:net';
import path from 'node:path';

export const ATRUST_PORTAL_ORIGIN = 'https://atrust.hrbust.edu.cn';
export const ATRUST_PORTAL_HOST = 'atrust.hrbust.edu.cn';
export const ATRUST_PAN_DOMAIN = 'atrust.hrbust.edu.cn';
export const ATRUST_CAS_ORIGIN = 'https://auth.hrbust.edu.cn';
export const ATRUST_CAS_DOMAIN = 'cas98874';
export const ATRUST_ACADEMIC_HOST = 'jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn';
export const ATRUST_ACADEMIC_ORIGIN = 'http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080';

const SESSION_COOKIE = 'bh_atrust_sid';
const ACADEMIC_BASE_HEADER = 'x-betterhrbust-academic-base';
const VPN_EXPIRED_HEADER = 'x-betterhrbust-vpn-expired';
const BROWSER_CLIENT_TYPE = 'SDPBrowserClient';
const DEFAULT_UA =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 BetterHRBUST';
const WISEDU_CHARS = 'ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678';
const MAX_SESSIONS = 128;
const MAX_UNAUTH_PER_IP = 8;
const SESSION_TTL_MS = 2 * 60 * 60 * 1000;
const MAX_JSON_BODY_BYTES = 1024 * 1024;
const MAX_PROXY_BODY_BYTES = 12 * 1024 * 1024;
const MAX_AUTH_BODY_BYTES = 4 * 1024 * 1024;
const MAX_PORTAL_SHELL_BYTES = 64 * 1024;
const PROXY_PATH_RE = /^\/(?:academic|homepage)(?:\/|$)/;
const HOMEPAGE_PATH_RE = /^\/homepage(?:\/|$)/;

const GATEWAY_COOKIES = new Set([
  'sdp_user_token',
  'sid',
  'sid.sig',
  'sid-legacy',
  'sid-legacy.sig',
  'straceid',
  'straceid.sig',
  'sdp_limit_auth_tag',
  'sdp_limit_auth_tag.sig'
]);

function httpError(message, statusCode) {
  const err = new Error(message);
  err.statusCode = statusCode;
  return err;
}

function mediaTypeOf(raw) {
  return String(raw || '').split(';')[0].trim().toLowerCase();
}

function isActiveContentType(raw) {
  const mt = mediaTypeOf(raw);
  return mt === 'text/html' || mt === 'image/svg+xml' || mt === 'application/xhtml+xml';
}

function sanitizeCaptchaContentType(raw, buf) {
  let mt = mediaTypeOf(raw);
  if (mt === 'image/jpg') mt = 'image/jpeg';
  if (['image/png', 'image/jpeg', 'image/gif', 'image/webp', 'image/bmp'].includes(mt)) {
    return mt;
  }
  if (buf && buf.length >= 4) {
    if (buf[0] === 0x89 && buf[1] === 0x50 && buf[2] === 0x4e && buf[3] === 0x47) return 'image/png';
    if (buf[0] === 0xff && buf[1] === 0xd8 && buf[2] === 0xff) return 'image/jpeg';
    if (buf[0] === 0x47 && buf[1] === 0x49 && buf[2] === 0x46) return 'image/gif';
    if (buf[0] === 0x42 && buf[1] === 0x4d) return 'image/bmp';
  }
  return 'image/png';
}

function isAcademicCookieName(name) {
  const lower = String(name || '').trim().toLowerCase();
  if (!lower || lower === SESSION_COOKIE || GATEWAY_COOKIES.has(lower)) return false;
  return lower === 'jsessionid' || lower.startsWith('bigipserver') || lower === 'serverid' || lower === 'route';
}

export function encryptCASPassword(password, salt) {
  const trimmed = String(salt || '').trim();
  if (!trimmed) {
    throw new Error('统一身份认证页面缺少加密盐参数');
  }
  const key = Buffer.from(trimmed, 'utf8');
  if (![16, 24, 32].includes(key.length)) {
    throw new Error(`统一身份认证加密盐长度异常（${key.length} 字节）`);
  }
  const randStr = (len) => {
    const bytes = crypto.randomBytes(len);
    let out = '';
    for (let i = 0; i < len; i += 1) {
      out += WISEDU_CHARS[bytes[i] % WISEDU_CHARS.length];
    }
    return out;
  };
  const prefix = randStr(64);
  const iv = Buffer.from(randStr(16), 'utf8');
  const cipher = crypto.createCipheriv(`aes-${key.length * 8}-cbc`, key, iv);
  const encrypted = Buffer.concat([cipher.update(Buffer.from(prefix + password, 'utf8')), cipher.final()]);
  return encrypted.toString('base64');
}

function normalizeDomain(raw) {
  let d = String(raw || '').trim().toLowerCase();
  if (!d) return '';
  if (d.startsWith('[')) {
    const closeIdx = d.indexOf(']');
    if (closeIdx > 0) d = d.slice(1, closeIdx);
    return d.replace(/^\.+/, '');
  }
  if (net.isIPv6(d)) {
    return d;
  }
  const firstColon = d.indexOf(':');
  if (firstColon >= 0 && firstColon === d.lastIndexOf(':')) {
    d = d.slice(0, firstColon);
  }
  return d.replace(/^\.+/, '');
}

function normalizePath(raw) {
  const p = String(raw || '').trim();
  return p && p.startsWith('/') ? p : '/';
}

function domainMatches(host, dom, hostOnly) {
  if (!dom) return false;
  if (host === dom) return true;
  return !hostOnly && host.endsWith(`.${dom}`);
}

function pathMatches(reqPath, cookiePath) {
  if (!cookiePath || cookiePath === '/' || reqPath === cookiePath) return true;
  if (reqPath.startsWith(cookiePath)) {
    return cookiePath.endsWith('/') || reqPath[cookiePath.length] === '/';
  }
  return false;
}

function parseSetCookieHeader(raw, reqUrl) {
  const parts = String(raw || '').split(';').map((s) => s.trim()).filter(Boolean);
  if (!parts.length) return null;
  const eq = parts[0].indexOf('=');
  if (eq <= 0) return null;
  const name = parts[0].slice(0, eq).trim();
  const value = parts[0].slice(eq + 1).trim();
  const reqHost = normalizeDomain(reqUrl.hostname);
  const item = {
    name,
    value,
    domain: reqHost,
    hostOnly: true,
    path: '/',
    secure: false,
    expiresAt: 0
  };
  let deleteNow = false;
  for (let i = 1; i < parts.length; i += 1) {
    const seg = parts[i];
    const [kRaw, ...vRest] = seg.split('=');
    const k = kRaw.trim().toLowerCase();
    const v = vRest.join('=').trim();
    if (k === 'domain' && v) {
      item.domain = normalizeDomain(v);
      item.hostOnly = false;
    } else if (k === 'path' && v) {
      item.path = normalizePath(v);
    } else if (k === 'secure') {
      item.secure = true;
    } else if (k === 'max-age') {
      const secs = Number(v);
      if (Number.isFinite(secs)) {
        if (secs <= 0) deleteNow = true;
        else item.expiresAt = Date.now() + secs * 1000;
      }
    } else if (k === 'expires' && v) {
      const ts = Date.parse(v);
      if (Number.isFinite(ts)) {
        if (ts <= Date.now()) deleteNow = true;
        else item.expiresAt = ts;
      }
    }
  }
  if (reqHost && item.domain !== reqHost && !reqHost.endsWith(`.${item.domain}`)) {
    return null;
  }
  return { item, deleteNow: deleteNow || value === '' };
}

class SimpleCookieJar {
  constructor() {
    this.map = new Map();
  }
  clear() {
    this.map.clear();
  }
  setFromResponse(res, reqUrl) {
    const list = typeof res.headers.getSetCookie === 'function' ? res.headers.getSetCookie() : [];
    for (const raw of list) {
      const parsed = parseSetCookieHeader(raw, reqUrl);
      if (!parsed) continue;
      const key = `${parsed.item.domain}\x1f${parsed.item.path}\x1f${parsed.item.name}`;
      if (parsed.deleteNow) this.map.delete(key);
      else this.map.set(key, parsed.item);
    }
  }
  headerFor(reqUrl) {
    const host = normalizeDomain(reqUrl.hostname);
    const isHttps = reqUrl.protocol === 'https:';
    const reqPath = reqUrl.pathname || '/';
    const now = Date.now();
    const out = [];
    for (const c of this.map.values()) {
      if (c.expiresAt > 0 && c.expiresAt <= now) continue;
      if (c.secure && !isHttps) continue;
      if (!domainMatches(host, c.domain, c.hostOnly)) continue;
      if (!pathMatches(reqPath, c.path)) continue;
      out.push(`${c.name}=${c.value}`);
    }
    return out.join('; ');
  }
  hasFor(name, reqUrl) {
    const host = normalizeDomain(reqUrl.hostname);
    const reqPath = reqUrl.pathname || '/';
    const now = Date.now();
    return [...this.map.values()].some(c => c.name === name && c.value &&
      !(c.expiresAt > 0 && c.expiresAt <= now) &&
      (!c.secure || reqUrl.protocol === 'https:') &&
      domainMatches(host, c.domain, c.hostOnly) && pathMatches(reqPath, c.path));
  }
  remove(name) {
    for (const [key, c] of this.map) {
      if (c.name === name) this.map.delete(key);
    }
  }
  has(name) {
    const now = Date.now();
    const lower = name.toLowerCase();
    for (const c of this.map.values()) {
      if (c.expiresAt > 0 && c.expiresAt <= now) continue;
      if (c.name.toLowerCase() === lower && c.value) return true;
    }
    return false;
  }
  get(name) {
    const now = Date.now();
    for (const c of this.map.values()) {
      if (c.expiresAt > 0 && c.expiresAt <= now) continue;
      if (c.name === name && c.value) return c.value;
    }
    return '';
  }
}

function parseCookiesFromRequest(req) {
  const raw = String(req.headers.cookie || '');
  const out = [];
  for (const seg of raw.split(';')) {
    const eq = seg.indexOf('=');
    if (eq <= 0) continue;
    out.push({ name: seg.slice(0, eq).trim(), value: seg.slice(eq + 1).trim() });
  }
  return out;
}

function readBodyWithLimit(req, limit) {
  const cl = Number(req.headers?.['content-length'] || '');
  if (Number.isFinite(cl) && cl > limit) {
    return Promise.reject(httpError('请求体超过大小限制', 413));
  }
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    let settled = false;
    const fail = (err) => {
      if (settled) return;
      settled = true;
      chunks.length = 0;
      reject(err);
    };
    req.on('data', (chunk) => {
      if (settled) return;
      size += chunk.length;
      if (size > limit) {
        req.pause();
        fail(httpError('请求体超过大小限制', 413));
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (settled) return;
      settled = true;
      resolve(Buffer.concat(chunks));
    });
    req.on('error', (err) => fail(err));
  });
}

async function readJsonBody(req) {
  const raw = await readBodyWithLimit(req, MAX_JSON_BODY_BYTES);
  try {
    const text = raw.toString('utf8').trim();
    return text ? JSON.parse(text) : {};
  } catch {
    throw httpError('JSON 格式不正确', 400);
  }
}

function readRawBody(req) {
  return readBodyWithLimit(req, MAX_PROXY_BODY_BYTES);
}

async function readResponseWithLimit(res, limit) {
  const cl = Number(res.headers.get('content-length') || '');
  if (Number.isFinite(cl) && cl > limit) {
    if (res.body && typeof res.body.cancel === 'function') {
      await res.body.cancel().catch(() => {});
    }
    throw httpError('上游响应超过大小限制', 502);
  }
  if (!res.body || typeof res.body.getReader !== 'function') {
    const buf = Buffer.from(await res.arrayBuffer());
    if (buf.length > limit) throw httpError('上游响应超过大小限制', 502);
    return buf;
  }
  const reader = res.body.getReader();
  const chunks = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > limit) {
        await reader.cancel().catch(() => {});
        throw httpError('上游响应超过大小限制', 502);
      }
      chunks.push(Buffer.from(value));
    }
  } finally {
    reader.releaseLock?.();
  }
  return Buffer.concat(chunks);
}

function sendJson(res, status, obj) {
  const payload = JSON.stringify(obj);
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Cache-Control', 'no-store');
  if (status === 413) {
    res.setHeader('Connection', 'close');
  }
  res.end(payload);
}

function extractInputAttr(htmlText, matcher) {
  const inputs = htmlText.match(/<input\b[^>]*>/gi) || [];
  for (const tag of inputs) {
    if (!matcher(tag)) continue;
    const m = tag.match(/\bvalue\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/i);
    if (m) return m[1] ?? m[2] ?? m[3] ?? '';
  }
  return '';
}

function parseCASLoginHtml(htmlText, serviceUrl, loginUrl) {
  // 优先定位 #pwdFromId 表单范围
  let scope = htmlText;
  const formMatch = htmlText.match(/<form\b[^>]*id=["']pwdFromId["'][\s\S]*?<\/form>/i);
  if (formMatch) scope = formMatch[0];

  const findSalt = (src) =>
    extractInputAttr(src, (t) => /\b(?:id|name)\s*=\s*["']pwdEncryptSalt["']/i.test(t));
  const findExec = (src) =>
    extractInputAttr(src, (t) => /\bname\s*=\s*["']execution["']/i.test(t));
  const findLt = (src) =>
    extractInputAttr(src, (t) => /\bname\s*=\s*["']lt["']/i.test(t));

  const salt = findSalt(scope) || findSalt(htmlText);
  const execution = findExec(scope) || findExec(htmlText);
  const lt = findLt(scope) || findLt(htmlText);
  if (!execution) {
    throw new Error('统一身份认证页面缺少 execution 参数');
  }
  return { serviceUrl, loginUrl, salt, execution, lt };
}

function extractCASErrorTip(htmlText) {
  for (const id of ['showErrorTip', 'msg', 'errorMsg']) {
    const m = htmlText.match(new RegExp(`<[^>]+\\bid=["']${id}["'][^>]*>([\\s\\S]*?)<\\/`, 'i'));
    if (m) {
      const clean = m[1].replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim();
      if (clean) return clean;
    }
  }
  return '';
}

function parseReAuthHtml(htmlText, viewUrl, fallbackService, username) {
  const mfa = {
    service: fallbackService,
    reAuthType: '',
    isMultifactor: 'true',
    username,
    maskedPhone: '',
    viewUrl
  };
  const blk = htmlText.match(/\breAuthParams\s*=\s*(\{[\s\S]*?\})\s*;/);
  if (blk) {
    const re = /["']?([A-Za-z0-9_]+)["']?\s*:\s*(?:"([^"]*)"|'([^']*)'|([A-Za-z0-9_.-]+))/g;
    let m;
    while ((m = re.exec(blk[1])) !== null) {
      const k = m[1];
      const v = m[2] ?? m[3] ?? m[4] ?? '';
      if (k === 'service' && v) mfa.service = v;
      if (k === 'reAuthType' && v) mfa.reAuthType = v;
      if (k === 'isMultifactor' && v) mfa.isMultifactor = v;
    }
  }
  const phone = htmlText.match(/1\d{2}\*{4}\d{4}/);
  if (phone) mfa.maskedPhone = phone[0];
  return mfa;
}

function looksLikePortalShell(bufOrText, contentType = '') {
  const mt = mediaTypeOf(contentType);
  if (mt && mt !== 'text/html' && mt !== 'application/xhtml+xml') {
    return false;
  }
  const sample = Buffer.isBuffer(bufOrText)
    ? bufOrText.subarray(0, MAX_PORTAL_SHELL_BYTES).toString('utf8')
    : String(bufOrText || '').slice(0, MAX_PORTAL_SHELL_BYTES);
  const lower = sample.toLowerCase();
  return (
    lower.includes('shortcut_main.js') ||
    lower.includes('shortcut_api.js') ||
    (lower.includes('<title>loading...</title>') &&
      (lower.includes('shortcutprereloadtime') || lower.includes('data-e2e="自动化工作台"')))
  );
}

function isRedirectStatus(code) {
  return [301, 302, 303, 307, 308].includes(code);
}

function isDefaultHttpsPort(u) {
  if (!u || u.protocol !== 'https:') return false;
  return u.port === '' || u.port === '443';
}

function normalizedHostWithPort(host, scheme) {
  const h = String(host || '').trim().toLowerCase();
  if (!h) return '';
  if (h.startsWith('[')) {
    const end = h.indexOf(']');
    if (end < 0) return h;
    const ip = h.slice(1, end);
    const rest = h.slice(end + 1);
    const port = rest.startsWith(':') ? rest.slice(1) : '';
    if (!port || (scheme === 'https' && port === '443') || (scheme === 'http' && port === '80')) {
      return ip;
    }
    return `[${ip}]:${port}`;
  }
  const idx = h.indexOf(':');
  if (idx < 0 || idx !== h.lastIndexOf(':')) return h;
  const hostPart = h.slice(0, idx);
  const port = h.slice(idx + 1);
  if (!port || (scheme === 'https' && port === '443') || (scheme === 'http' && port === '80')) {
    return hostPart;
  }
  return `${hostPart}:${port}`;
}

function sameOriginUrl(raw, expectedScheme, expectedHost) {
  const text = String(raw || '').trim();
  if (!text || text.toLowerCase() === 'null') return false;
  try {
    const u = new URL(text);
    const scheme = u.protocol.slice(0, -1).toLowerCase();
    if (scheme !== 'http' && scheme !== 'https') return false;
    if (scheme !== expectedScheme) return false;
    return normalizedHostWithPort(u.host, scheme) === normalizedHostWithPort(expectedHost, expectedScheme);
  } catch {
    return false;
  }
}

/**
 * 创建 Vite 可挂载的 aTrust 中间件。
 */
export function createATrustMiddleware(options = {}) {
  const portalOrigin = String(options.portalOrigin || ATRUST_PORTAL_ORIGIN).replace(/\/+$/, '');
  const casOrigin = String(options.casOrigin || ATRUST_CAS_ORIGIN).replace(/\/+$/, '');
  const academicOrigin = String(options.academicOrigin || ATRUST_ACADEMIC_ORIGIN).replace(/\/+$/, '');
  const casDomain = String(options.casDomain || ATRUST_CAS_DOMAIN);
  const maxSessions = Number(options.maxSessions) > 0 ? Number(options.maxSessions) : MAX_SESSIONS;
  const maxUnauthPerIP = Number(options.maxUnauthPerIP) > 0 ? Number(options.maxUnauthPerIP) : MAX_UNAUTH_PER_IP;
  const maxUnauthSessions =
    Number(options.maxUnauthSessions) > 0
      ? Number(options.maxUnauthSessions)
      : Math.max(1, Math.floor(maxSessions / 2));
  const maxProxyBodyBytes =
    Number(options.maxProxyBodyBytes) > 0 ? Number(options.maxProxyBodyBytes) : MAX_PROXY_BODY_BYTES;
  const secureCookieOpt = typeof options.secureCookie === 'boolean' ? options.secureCookie : null;
  const trustProxyHeaders = Boolean(options.trustProxyHeaders);

  const portalParsed = new URL(portalOrigin);
  const casParsed = new URL(casOrigin);
  const academicParsed = new URL(academicOrigin);
  const sessions = new Map();

  function isRequestHttps(req) {
    if (secureCookieOpt !== null) return secureCookieOpt;
    if (req?.socket?.encrypted) return true;
    if (trustProxyHeaders) {
      const proto = String(req?.headers?.['x-forwarded-proto'] || '').split(',')[0].trim().toLowerCase();
      if (proto === 'https') return true;
    }
    return false;
  }

  function formatSessionCookie(value, maxAge, req) {
    const parts = [
      `${SESSION_COOKIE}=${value}`,
      'Path=/',
      'HttpOnly',
      'SameSite=Lax',
      `Max-Age=${maxAge}`
    ];
    if (isRequestHttps(req)) parts.push('Secure');
    return parts.join('; ');
  }

  function isSessionAuthenticated(s) {
    return !!s && (s.authenticated || s.gwJar.has('sid') || s.gwJar.has('sdp_user_token'));
  }

  function getSession(req, res, create, protectAuthenticated = false) {
    const now = Date.now();
    for (const [k, v] of sessions.entries()) {
      if (now - v.lastActive > SESSION_TTL_MS) sessions.delete(k);
    }
    const cookies = parseCookiesFromRequest(req);
    const sid = cookies.find((c) => c.name === SESSION_COOKIE)?.value || '';
    if (sid && sessions.has(sid)) {
      const s = sessions.get(sid);
      s.lastActive = now;
      return s;
    }
    if (!create) return null;

    const clientIP = String(req?.socket?.remoteAddress || '');
    const findOldestUnauth = (matchIP = '') => {
      let oldestKey = '';
      let oldestAt = Infinity;
      for (const [k, v] of sessions.entries()) {
        if (isSessionAuthenticated(v)) continue;
        if (matchIP && v.clientIP !== matchIP) continue;
        if (v.lastActive < oldestAt) {
          oldestAt = v.lastActive;
          oldestKey = k;
        }
      }
      return oldestKey;
    };

    let unauthTotal = 0;
    let unauthIP = 0;
    for (const v of sessions.values()) {
      if (!isSessionAuthenticated(v)) {
        unauthTotal += 1;
        if (v.clientIP === clientIP) unauthIP += 1;
      }
    }
    if (unauthIP >= maxUnauthPerIP) {
      const k = findOldestUnauth(clientIP);
      if (k) {
        sessions.delete(k);
        unauthTotal -= 1;
      }
    }
    if (unauthTotal >= maxUnauthSessions) {
      const k = findOldestUnauth('');
      if (k) sessions.delete(k);
    }

    if (sessions.size >= maxSessions) {
      const unauthKey = findOldestUnauth('');
      if (unauthKey) {
        sessions.delete(unauthKey);
      } else if (protectAuthenticated) {
        throw httpError('会话容量已满，请稍后再试', 429);
      } else {
        let oldestKey = '';
        let oldestAt = Infinity;
        for (const [k, v] of sessions.entries()) {
          if (v.lastActive < oldestAt) {
            oldestAt = v.lastActive;
            oldestKey = k;
          }
        }
        if (oldestKey) sessions.delete(oldestKey);
      }
    }
    const newId = crypto.randomBytes(24).toString('hex');
    const session = {
      id: newId,
      clientIP,
      authenticated: false,
      lastActive: now,
      deviceId: '00' + crypto.randomBytes(16).toString('hex'),
      username: '',
      gwJar: new SimpleCookieJar(),
      casJar: new SimpleCookieJar(),
      challenge: null,
      mfa: null
    };
    sessions.set(newId, session);
    res.setHeader(
      'Set-Cookie',
      formatSessionCookie(newId, Math.floor(SESSION_TTL_MS / 1000), req)
    );
    return session;
  }

  function serviceUrl() {
    let host = portalParsed.host;
    if (portalParsed.protocol === 'https:' && !portalParsed.port) {
      host = `${portalParsed.hostname}:443`;
    }
    return `${portalParsed.protocol}//${host}/passport/v1/auth/cas?sfDomain=${encodeURIComponent(casDomain)}`;
  }

  function isPortalUrl(u) {
    if (!u) return false;
    if (u.origin.toLowerCase() === portalParsed.origin.toLowerCase()) return true;
    return normalizeDomain(u.hostname) === ATRUST_PORTAL_HOST && isDefaultHttpsPort(u);
  }

  function isAllowedRedirectUrl(u) {
    if (!u || !['http:', 'https:'].includes(u.protocol) || u.username || u.password) return false;
    const originLower = u.origin.toLowerCase();
    if (
      originLower === portalParsed.origin.toLowerCase() ||
      originLower === casParsed.origin.toLowerCase() ||
      originLower === academicParsed.origin.toLowerCase()
    ) {
      return true;
    }
    const host = normalizeDomain(u.hostname);
    if (host === 'auth.hrbust.edu.cn' || host === ATRUST_PORTAL_HOST || host === ATRUST_PAN_DOMAIN) {
      return isDefaultHttpsPort(u);
    }
    if (host.endsWith(`.${ATRUST_PAN_DOMAIN}`)) {
      return isDefaultHttpsPort(u);
    }
    return false;
  }

  function isPortalLoginUrl(raw) {
    try {
      const u = new URL(raw);
      if (!isPortalUrl(u)) return false;
      const p = u.pathname.toLowerCase();
      if (p.startsWith('/portal/shortcut.html')) {
        if (String(u.searchParams.get('dest') || '').toLowerCase().includes('login')) return true;
        if (u.searchParams.get('appUrl') && !u.searchParams.get('source')) return true;
      }
      return p === '/portal' || p === '/portal/' || p.startsWith('/portal/index.html');
    } catch {
      return false;
    }
  }

  function isVerifyUrl(raw) {
    try {
      const u = new URL(raw);
      return isPortalUrl(u) && u.pathname.toLowerCase().startsWith('/controller/v1/public/verify');
    } catch {
      return false;
    }
  }

  function rewriteUpstreamLocation(rawLoc, prefix) {
    try {
      const u = new URL(rawLoc);
      if (!['http:', 'https:'].includes(u.protocol)) return rawLoc;
      const host = normalizeDomain(u.hostname);
      const matchesAcademic = u.origin.toLowerCase() === academicParsed.origin.toLowerCase();
      const matchesOfficial = host === 'jwzx.hrbust.edu.cn';
      if (!matchesAcademic && !matchesOfficial) return rawLoc;
      const lp = u.pathname.toLowerCase();
      let rewritten = '';
      if (lp === '/academic' || lp.startsWith('/academic/')) {
        rewritten = lp === '/academic' ? '/academic/' : `/academic${u.pathname.slice('/academic'.length)}`;
      } else if (lp === '/homepage' || lp.startsWith('/homepage/')) {
        rewritten = lp === '/homepage' ? '/homepage/' : `/homepage${u.pathname.slice('/homepage'.length)}`;
      } else {
        return rawLoc;
      }
      return `${rewritten}${u.search}${u.hash}`;
    } catch {
      return rawLoc;
    }
  }

  async function upstreamFetch(session, targetUrl, { method = 'GET', headers = {}, body } = {}) {
    const u = new URL(targetUrl);
    const cookieParts = [];
    const gwCookie = session.gwJar.headerFor(u);
    const casCookie = session.casJar.headerFor(u);
    if (gwCookie) cookieParts.push(gwCookie);
    if (casCookie) cookieParts.push(casCookie);
    const reqHeaders = {
      'User-Agent': DEFAULT_UA,
      'Accept-Language': 'zh-CN,zh;q=0.9',
      ...headers
    };
    if (cookieParts.length) reqHeaders.Cookie = cookieParts.join('; ');

    const res = await fetch(u, {
      method,
      headers: reqHeaders,
      body,
      redirect: 'manual',
      signal: AbortSignal.timeout(25000)
    });
    const setCookies = typeof res.headers.getSetCookie === 'function' ? res.headers.getSetCookie() : [];
    const portalHit = isPortalUrl(u);
    for (const raw of setCookies) {
      const parsed = parseSetCookieHeader(raw, u);
      if (!parsed) continue;
      const nameLower = parsed.item.name.toLowerCase();
      const targetJar =
        GATEWAY_COOKIES.has(nameLower) || (portalHit && nameLower !== 'jsessionid')
          ? session.gwJar
          : session.casJar;
      const key = `${parsed.item.domain}\x1f${parsed.item.path}\x1f${parsed.item.name}`;
      if (parsed.deleteNow) targetJar.map.delete(key);
      else targetJar.map.set(key, parsed.item);
    }
    const buf = await readResponseWithLimit(res, MAX_AUTH_BODY_BYTES);
    return { res, buf };
  }

  async function beginCASLogin(session) {
    session.casJar.clear();
    await upstreamFetch(
      session,
      `${portalOrigin}/passport/v1/public/authConfig?needTicket=1&clientType=${BROWSER_CLIENT_TYPE}&platform=Windows&lang=zh-CN`,
      { headers: { 'x-sdp-traceid': crypto.randomBytes(8).toString('hex') } }
    );
    const svc = serviceUrl();
    const loginUrl = `${casOrigin}/authserver/login?service=${encodeURIComponent(svc)}`;
    const { res, buf } = await upstreamFetch(session, loginUrl);
    if (res.status >= 400) throw new Error(`统一身份认证页面异常（HTTP ${res.status}）`);
    return parseCASLoginHtml(buf.toString('utf8'), svc, loginUrl);
  }

  function hasAcademicToken(session) {
    return session.gwJar.hasFor('sdp_user_token', new URL(`${academicOrigin}/academic/`));
  }

  async function ensureWebProxyToken(session) {
    let cur = `${academicOrigin}/academic/`;
    for (let hop = 0; hop < 10; hop += 1) {
      const { res, buf } = await upstreamFetch(session, cur);
      if (isRedirectStatus(res.status)) {
        const loc = res.headers.get('location');
        if (!loc) break;
        let nextUrl;
        try {
          nextUrl = new URL(loc, cur);
        } catch {
          throw new Error('VPN_EXPIRED');
        }
        if (['http:', 'https:'].includes(nextUrl.protocol) && !nextUrl.username && !nextUrl.password &&
            nextUrl.hostname === 'jwzx.hrbust.edu.cn' && /^\/(academic|homepage)\//i.test(nextUrl.pathname)) {
          if (hasAcademicToken(session)) return;
          throw new Error('VPN_EXPIRED');
        }
        if (!isAllowedRedirectUrl(nextUrl) || (!isPortalUrl(nextUrl) && nextUrl.origin !== academicParsed.origin)) throw new Error('VPN_EXPIRED');
        const next = nextUrl.href;
        if (isPortalLoginUrl(next)) throw new Error('VPN_EXPIRED');
        cur = next;
        continue;
      }
      if (res.status >= 200 && res.status < 300 && buf.length <= 32768) {
        const jsLocation = buf.toString('utf8').match(/\bvar\s+locationUrl\s*=\s*["']([^"']+)["']/i)?.[1];
        if (jsLocation) {
          const verify = new URL(jsLocation, cur);
          if (!isAllowedRedirectUrl(verify) || !isVerifyUrl(verify.href)) throw new Error('VPN_EXPIRED');
          cur = verify.href;
          continue;
        }
      }
      if (isPortalUrl(new URL(cur)) || looksLikePortalShell(buf, res.headers.get('content-type') || '')) {
        throw new Error('VPN_EXPIRED');
      }
      if (res.status === 401 || res.status === 403) throw new Error('VPN_EXPIRED');
      if (res.status < 200 || res.status >= 300) throw new Error(`通过 aTrust 访问教务异常（HTTP ${res.status}）`);
      if (!hasAcademicToken(session)) {
        throw new Error('VPN_EXPIRED');
      }
      return;
    }
    throw new Error('VPN_EXPIRED');
  }

  async function completeATrustCallback(session, callbackUrl, username) {
    const { res: cbRes } = await upstreamFetch(session, callbackUrl);
    if (cbRes.status >= 400) throw new Error(`aTrust 回调异常（HTTP ${cbRes.status}）`);
    let envTicket = '';
    const cbLoc = cbRes.headers.get('location');
    if (cbLoc) {
      try {
        const u = new URL(cbLoc, callbackUrl);
        const rawData = u.searchParams.get('data');
        if (rawData) envTicket = JSON.parse(rawData).ticket || '';
      } catch {
        // 忽略
      }
    }
    const traceId = session.gwJar.get('straceid') || crypto.randomBytes(8).toString('hex');
    // 关键协议规则：必须带 mod=1，绝不重置会话
    const { res: cfgRes, buf: cfgBuf } = await upstreamFetch(
      session,
      `${portalOrigin}/passport/v1/public/authConfig?mod=1&clientType=${BROWSER_CLIENT_TYPE}&platform=Windows&lang=zh-CN`,
      { headers: { 'x-sdp-traceid': traceId, Referer: `${portalOrigin}/portal/shortcut.html` } }
    );
    let csrf = cfgRes.headers.get('x-csrf-token') || '';
    try {
      csrf = JSON.parse(cfgBuf.toString('utf8'))?.data?.csrfToken || csrf;
    } catch {
      // 忽略
    }
    if (envTicket) {
      const { res: repRes, buf: repBuf } = await upstreamFetch(
        session,
        `${portalOrigin}/controller/v1/public/reportEnv?clientType=${BROWSER_CLIENT_TYPE}&platform=Windows&lang=zh-CN`,
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json;charset=UTF-8',
            'x-csrf-token': csrf,
            'x-sdp-traceid': traceId,
            Origin: portalOrigin,
            Referer: `${portalOrigin}/portal/shortcut.html`
          },
          body: JSON.stringify({
            ticket: envTicket,
            deviceId: session.deviceId,
            env: { endpoint: { device_id: session.deviceId, device: { type: 'browser' } } }
          })
        }
      );
      if (repRes.status >= 400) throw new Error(`上报浏览器环境失败（HTTP ${repRes.status}）`);
      let repJson;
      try {
        repJson = JSON.parse(repBuf.toString('utf8'));
      } catch {
        throw new Error('解析上报环境响应失败');
      }
      if (repJson.code !== 0) throw new Error(repJson.message || '上报浏览器环境被拒绝');
    }
    const { res: chkRes, buf: chkBuf } = await upstreamFetch(
      session,
      `${portalOrigin}/passport/v1/auth/authCheck?clientType=${BROWSER_CLIENT_TYPE}&platform=Windows&lang=zh-CN`,
      {
        headers: {
          'x-csrf-token': csrf,
          'x-sdp-traceid': traceId,
          Referer: `${portalOrigin}/portal/shortcut.html`
        }
      }
    );
    if (chkRes.status >= 400) throw new Error(`确认 aTrust 在线失败（HTTP ${chkRes.status}）`);
    let chkJson;
    try {
      chkJson = JSON.parse(chkBuf.toString('utf8'));
    } catch {
      throw new Error('解析 aTrust 认证确认响应失败');
    }
    if (chkJson.code !== 0) throw new Error(chkJson.message || 'aTrust 认证确认失败');
    if (chkJson.data?.onlineInfo?.isOnline !== true) {
      const nextSvc = String(chkJson.data?.nextService || '').trim();
      throw new Error(
        nextSvc ? `aTrust 仍需额外验证（${nextSvc}），请通过原生客户端完成` : 'aTrust 在线状态校验未通过，请重新登录'
      );
    }
    session.username = username;
    await ensureWebProxyToken(session);
  }

  async function followCASRedirect(res, session, baseUrl, location, svc, username) {
    let curBase = baseUrl;
    let nextLoc = String(location || '').trim();
    for (let hop = 0; hop < 6 && nextLoc; hop += 1) {
      let parsed;
      try {
        parsed = new URL(nextLoc, curBase);
      } catch {
        break;
      }
      if (!isAllowedRedirectUrl(parsed)) break;
      const resolved = parsed.href;
      const lp = parsed.pathname.toLowerCase();
      if (lp.includes('/reauthcheck/')) {
        const { buf } = await upstreamFetch(session, resolved);
        const mfa = parseReAuthHtml(buf.toString('utf8'), resolved, svc, username);
        session.mfa = mfa;
        if (mfa.reAuthType !== '3') {
          sendJson(res, 200, {
            status: 'fallback_browser',
            message: `当前账号触发非短信二次验证（类型 ${mfa.reAuthType || '未知'}），请改用桌面端内置浏览器登录`,
            portalUrl: portalOrigin
          });
          return;
        }
        sendJson(res, 200, {
          status: 'need_mfa',
          message: '统一身份认证需要短信验证码二次验证',
          maskedPhone: mfa.maskedPhone,
          reAuthType: mfa.reAuthType
        });
        return;
      }
      if (isPortalUrl(parsed) && lp.startsWith('/passport/v1/auth/cas')) {
        await completeATrustCallback(session, resolved, username);
        session.authenticated = true;
        session.challenge = null;
        session.mfa = null;
        sendJson(res, 200, {
          status: 'done',
          connected: true,
          hasWebProxy: hasAcademicToken(session),
          username: session.username,
          message: '校园 VPN（aTrust）已连接'
        });
        return;
      }
      const { res: hopRes } = await upstreamFetch(session, resolved);
      if (!isRedirectStatus(hopRes.status)) break;
      curBase = resolved;
      nextLoc = String(hopRes.headers.get('location') || '').trim();
    }
    sendJson(res, 200, {
      status: 'fallback_browser',
      message: '统一身份认证跳转至未预期的验证页',
      portalUrl: portalOrigin
    });
  }

  function isATrustTargetHeader(raw) {
    if (!raw) return false;
    try {
      const u = new URL(String(raw).trim());
      const host = normalizeDomain(u.hostname);
      return host === ATRUST_ACADEMIC_HOST || host === normalizeDomain(academicParsed.hostname);
    } catch {
      return false;
    }
  }

  async function proxyATrustRequest(req, res, prefix) {
    const session = getSession(req, res, false);
    if (!session || (!session.gwJar.has('sdp_user_token') && !session.gwJar.has('sid'))) {
      res.setHeader(VPN_EXPIRED_HEADER, '1');
      sendJson(res, 511, { error: '校园 VPN（aTrust）未连接或会话已过期，请先重新连接 aTrust' });
      return;
    }

    const rawUrl = String(req.url || '/');
    const qIdx = rawUrl.indexOf('?');
    const rawPathname = qIdx >= 0 ? rawUrl.slice(0, qIdx) : rawUrl;
    const rawSearch = qIdx >= 0 ? rawUrl.slice(qIdx) : '';
    const hadTrailingSlash = rawPathname.endsWith('/');
    let cleanedPath = path.posix.normalize(rawPathname || prefix);
    if (cleanedPath !== prefix && !cleanedPath.startsWith(`${prefix}/`)) {
      sendJson(res, 400, { error: '非法请求路径' });
      return;
    }
    if (hadTrailingSlash && !cleanedPath.endsWith('/')) {
      cleanedPath += '/';
    }

    const targetUrl = `${academicOrigin}${cleanedPath}${rawSearch}`;
    const bodyBuf = ['GET', 'HEAD'].includes(String(req.method || 'GET').toUpperCase())
      ? undefined
      : await readBodyWithLimit(req, maxProxyBodyBytes);

    const doForward = async () => {
      const target = new URL(targetUrl);
      // 仅透传教务会话 Cookie（白名单），绝不泄露同源应用 Cookie 或 bh_atrust_sid
      const cookieParts = parseCookiesFromRequest(req)
        .filter((c) => isAcademicCookieName(c.name))
        .map((c) => `${c.name}=${c.value}`);
      const gwHeader = session.gwJar.headerFor(target);
      if (gwHeader) cookieParts.push(gwHeader);

      const headers = {
        'User-Agent': DEFAULT_UA,
        Referer: `${academicOrigin}${prefix}/`
      };
      if (req.headers.accept) headers.Accept = req.headers.accept;
      if (req.headers['content-type']) headers['Content-Type'] = req.headers['content-type'];
      if (req.headers['x-requested-with']) headers['X-Requested-With'] = req.headers['x-requested-with'];
      if (cookieParts.length) headers.Cookie = cookieParts.join('; ');

      return fetch(target, {
        method: req.method,
        headers,
        body: bodyBuf && bodyBuf.length ? bodyBuf : undefined,
        redirect: 'manual',
        signal: AbortSignal.timeout(30000)
      });
    };

    let upRes = await doForward();
    if (isRedirectStatus(upRes.status)) {
      let loc = '';
      try {
        loc = new URL(upRes.headers.get('location') || '', targetUrl).href;
      } catch {
        loc = '';
      }
      if (loc && isVerifyUrl(loc)) {
        try {
          await ensureWebProxyToken(session);
        } catch {
          res.setHeader(VPN_EXPIRED_HEADER, '1');
          sendJson(res, 511, { error: '校园 VPN（aTrust）会话已过期，请重新连接' });
          return;
        }
        upRes = await doForward();
      } else if (loc && isPortalLoginUrl(loc)) {
        res.setHeader(VPN_EXPIRED_HEADER, '1');
        sendJson(res, 511, { error: '校园 VPN（aTrust）未连接或会话已过期，请先重新连接' });
        return;
      }
    }

    const upContentType = upRes.headers.get('content-type') || '';
    const outBuf = await readResponseWithLimit(upRes, maxProxyBodyBytes);
    if (looksLikePortalShell(outBuf, upContentType)) {
      res.setHeader(VPN_EXPIRED_HEADER, '1');
      sendJson(res, 511, { error: '校园 VPN（aTrust）未连接或会话已过期，请先重新连接' });
      return;
    }

    const skipHeaders = new Set([
      'content-length',
      'transfer-encoding',
      'connection',
      'keep-alive',
      'proxy-authenticate',
      'proxy-authorization',
      'te',
      'trailer',
      'upgrade',
      'set-cookie',
      'location',
      'content-encoding',
      'x-content-type-options',
      'content-security-policy',
      'x-frame-options'
    ]);
    const connHeader = upRes.headers.get('connection');
    if (connHeader) {
      for (const token of connHeader.split(',')) {
        const name = token.trim().toLowerCase();
        if (name) skipHeaders.add(name);
      }
    }

    res.statusCode = upRes.status;
    for (const [k, v] of upRes.headers.entries()) {
      if (skipHeaders.has(k.toLowerCase())) continue;
      res.setHeader(k, v);
    }
    res.setHeader('X-Content-Type-Options', 'nosniff');
    if (isActiveContentType(upContentType)) {
      res.setHeader('Content-Security-Policy', 'sandbox allow-forms');
      res.setHeader('X-Frame-Options', 'DENY');
    }
    const rawLoc = upRes.headers.get('location');
    if (rawLoc) {
      res.setHeader('Location', rewriteUpstreamLocation(rawLoc, prefix));
    }
    const setCookies = typeof upRes.headers.getSetCookie === 'function' ? upRes.headers.getSetCookie() : [];
    const clientCookies = [];
    const reqIsHttps = isRequestHttps(req);
    for (const raw of setCookies) {
      const parsed = parseSetCookieHeader(raw, new URL(targetUrl));
      if (!parsed) continue;
      const nameLower = parsed.item.name.toLowerCase();
      if (GATEWAY_COOKIES.has(nameLower)) {
        const key = `${parsed.item.domain}\x1f${parsed.item.path}\x1f${parsed.item.name}`;
        if (parsed.deleteNow) session.gwJar.map.delete(key);
        else session.gwJar.map.set(key, parsed.item);
        continue;
      }
      if (prefix === '/homepage' && nameLower === 'jsessionid') continue;
      let rewritten = raw.replace(/;\s*domain=[^;]*/gi, '');
      if (!reqIsHttps) {
        rewritten = rewritten.replace(/;\s*secure\b/gi, '');
      } else if (!/;\s*secure\b/i.test(rewritten)) {
        rewritten += '; Secure';
      }
      clientCookies.push(rewritten);
    }
    if (clientCookies.length) {
      res.setHeader('Set-Cookie', clientCookies);
    }
    res.end(outBuf);
  }

  return async function atrustMiddleware(req, res, next) {
    const urlPath = String(req.url || '').split('?')[0];

    // 1. `/__atrust/*` 认证与状态接口
    if (urlPath.startsWith('/__atrust/')) {
      try {
        const method = String(req.method || 'GET').toUpperCase();
        if (method === 'POST') {
          const expectedScheme = isRequestHttps(req) ? 'https' : 'http';
          const host = String(req.headers.host || '').trim();
          const origin = String(req.headers.origin || '').trim();
          const referer = String(req.headers.referer || '').trim();
          if (origin) {
            if (!sameOriginUrl(origin, expectedScheme, host)) {
              sendJson(res, 403, { error: '拒绝跨站请求' });
              return;
            }
          } else if (referer) {
            if (!sameOriginUrl(referer, expectedScheme, host)) {
              sendJson(res, 403, { error: '拒绝跨站请求' });
              return;
            }
          } else if (!String(req.headers['x-requested-with'] || '').trim()) {
            sendJson(res, 403, { error: '拒绝缺少来源校验头的跨站请求' });
            return;
          }
        }

        if (urlPath === '/__atrust/status' && method === 'GET') {
          const s = getSession(req, res, false);
          const hasPortal = !!s && s.gwJar.has('sid') && s.gwJar.has('sid.sig');
          const hasWebProxy = !!s && hasAcademicToken(s);
          sendJson(res, 200, {
            supported: true,
            connected: hasWebProxy,
            hasPortal,
            hasWebProxy,
            username: s ? s.username : ''
          });
          return;
        }

        if (urlPath === '/__atrust/captcha' && method === 'GET') {
          const s = getSession(req, res, true, true);
          const { res: cRes, buf } = await upstreamFetch(
            s,
            `${casOrigin}/authserver/getCaptcha.htl?_t=${Date.now()}`
          );
          if (cRes.status >= 400 || !buf.length) {
            sendJson(res, 502, { error: '获取统一身份认证验证码失败' });
            return;
          }
          const ct = sanitizeCaptchaContentType(cRes.headers.get('content-type') || '', buf);
          sendJson(res, 200, { captchaDataUrl: `data:${ct};base64,${buf.toString('base64')}` });
          return;
        }

        if (urlPath === '/__atrust/login' && method === 'POST') {
          const body = await readJsonBody(req);
          const username = String(body.username || '').trim();
          const password = String(body.password || '');
          const captcha = String(body.captcha || '').trim();
          if (!username || !password) {
            sendJson(res, 400, { error: '请输入统一身份认证学工号和密码' });
            return;
          }
          const s = getSession(req, res, true, false);
          // 每次重新发起账号密码登录都清空上一轮 MFA 状态，防止跨账号残留
          s.mfa = null;
          if (!s.challenge || !s.challenge.execution) {
            s.challenge = await beginCASLogin(s);
          }
          let encPwd;
          try {
            encPwd = encryptCASPassword(password, s.challenge.salt);
          } catch (err) {
            s.challenge = null;
            sendJson(res, 502, { error: err?.message || '统一身份认证加密参数异常' });
            return;
          }
          const form = new URLSearchParams({
            username,
            password: encPwd,
            captcha,
            _eventId: 'submit',
            cllt: 'userNameLogin',
            dllt: 'generalLogin',
            lt: s.challenge.lt || '',
            execution: s.challenge.execution
          });
          const { res: pRes, buf: pBuf } = await upstreamFetch(s, s.challenge.loginUrl, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/x-www-form-urlencoded',
              Origin: casOrigin,
              Referer: s.challenge.loginUrl
            },
            body: form.toString()
          });
          if (isRedirectStatus(pRes.status)) {
            await followCASRedirect(res, s, s.challenge.loginUrl, pRes.headers.get('location'), s.challenge.serviceUrl, username);
            return;
          }
          const html = pBuf.toString('utf8');
          try {
            s.challenge = parseCASLoginHtml(html, s.challenge.serviceUrl, s.challenge.loginUrl);
          } catch {
            s.challenge = null;
          }
          const tip = extractCASErrorTip(html);
          let needCap = tip.includes('验证码');
          if (!needCap) {
            try {
              const { buf: nBuf } = await upstreamFetch(
                s,
                `${casOrigin}/authserver/checkNeedCaptcha.htl?username=${encodeURIComponent(username)}&_=${Date.now()}`,
                { headers: { 'X-Requested-With': 'XMLHttpRequest' } }
              );
              needCap = !!JSON.parse(nBuf.toString('utf8')).isNeed;
            } catch {
              needCap = false;
            }
          }
          if (needCap) {
            let captchaDataUrl = '';
            try {
              const { res: cRes, buf: cBuf } = await upstreamFetch(
                s,
                `${casOrigin}/authserver/getCaptcha.htl?_t=${Date.now()}`
              );
              const ct = sanitizeCaptchaContentType(cRes.headers.get('content-type') || '', cBuf);
              if (cBuf.length) captchaDataUrl = `data:${ct};base64,${cBuf.toString('base64')}`;
            } catch {
              // 忽略
            }
            sendJson(res, 200, {
              status: 'need_captcha',
              message: tip || '统一身份认证需要输入图片验证码',
              captchaDataUrl
            });
            return;
          }
          sendJson(res, 401, { error: tip || '统一身份认证登录失败，请检查学工号和密码' });
          return;
        }

        if (urlPath === '/__atrust/sms/send' && method === 'POST') {
          const s = getSession(req, res, false);
          if (!s || !s.mfa || s.mfa.reAuthType !== '3') {
            sendJson(res, 400, { error: '当前不在短信二次验证阶段' });
            return;
          }
          const form = new URLSearchParams({
            userName: s.mfa.username,
            authCodeTypeName: 'reAuthDynamicCodeType'
          });
          const { res: sRes, buf } = await upstreamFetch(
            s,
            `${casOrigin}/authserver/dynamicCode/getDynamicCodeByReauth.do`,
            {
              method: 'POST',
              headers: {
                'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
                'X-Requested-With': 'XMLHttpRequest',
                Origin: casOrigin,
                Referer: s.mfa.viewUrl
              },
              body: form.toString()
            }
          );
          if (sRes.status >= 400) {
            sendJson(res, 502, { error: '发送短信验证码失败' });
            return;
          }
          const data = JSON.parse(buf.toString('utf8'));
          if (!['success', 'ok'].includes(String(data.res || '').toLowerCase())) {
            sendJson(res, 400, { error: data.returnMessage || data.msg || '发送短信验证码失败' });
            return;
          }
          if (data.mobile) s.mfa.maskedPhone = data.mobile;
          sendJson(res, 200, {
            mobile: s.mfa.maskedPhone,
            message: data.returnMessage || '短信验证码已发送',
            cooldownSeconds: Number(data.codeTime) > 0 ? Number(data.codeTime) : 120
          });
          return;
        }

        if (urlPath === '/__atrust/sms/verify' && method === 'POST') {
          const body = await readJsonBody(req);
          const code = String(body.code || '').trim();
          const skip = body.skipTmpReAuth !== false;
          const s = getSession(req, res, false);
          if (!code) {
            sendJson(res, 400, { error: '请输入短信验证码' });
            return;
          }
          if (!s || !s.mfa) {
            sendJson(res, 400, { error: '当前不在短信二次验证阶段' });
            return;
          }
          const form = new URLSearchParams({
            service: s.mfa.service,
            reAuthType: s.mfa.reAuthType || '3',
            isMultifactor: s.mfa.isMultifactor || 'true',
            password: '',
            dynamicCode: code,
            uuid: '',
            answer1: '',
            answer2: '',
            otpCode: '',
            skipTmpReAuth: skip ? 'true' : 'false'
          });
          const { res: vRes, buf } = await upstreamFetch(
            s,
            `${casOrigin}/authserver/reAuthCheck/reAuthSubmit.do`,
            {
              method: 'POST',
              headers: {
                'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
                'X-Requested-With': 'XMLHttpRequest',
                Origin: casOrigin,
                Referer: s.mfa.viewUrl
              },
              body: form.toString()
            }
          );
          if (vRes.status >= 400) {
            sendJson(res, 502, { error: '校验短信验证码失败' });
            return;
          }
          const data = JSON.parse(buf.toString('utf8'));
          if (!String(data.code || '').toLowerCase().includes('success')) {
            sendJson(res, 401, { error: data.msg || '短信验证码错误或已过期' });
            return;
          }
          const retryUrl = `${casOrigin}/authserver/login?service=${encodeURIComponent(s.mfa.service)}`;
          const { res: rRes } = await upstreamFetch(s, retryUrl);
          if (!isRedirectStatus(rRes.status)) {
            sendJson(res, 502, { error: '短信验证通过，但获取 aTrust 登录票据失败' });
            return;
          }
          await followCASRedirect(res, s, retryUrl, rRes.headers.get('location'), s.mfa.service, s.mfa.username);
          return;
        }

        if (urlPath === '/__atrust/check' && method === 'POST') {
          const s = getSession(req, res, false);
          if (!s) {
            sendJson(res, 200, { online: false, hasWebProxy: false, hasPortal: false, username: '' });
            return;
          }
          let portalOnline = false;
          let portalError = null;
          try {
            const { res: cfgRes, buf } = await upstreamFetch(
              s,
              `${portalOrigin}/passport/v1/public/authConfig?mod=1&clientType=${BROWSER_CLIENT_TYPE}&platform=Windows&lang=zh-CN`,
              { headers: { 'x-sdp-traceid': s.gwJar.get('straceid') || crypto.randomBytes(8).toString('hex') } }
            );
            if (cfgRes.status === 200) {
              const payload = JSON.parse(buf.toString('utf8'));
              const isLogin = payload?.data?.isLogin;
              portalOnline = payload?.code === 0 && (isLogin === 1 || isLogin === true || isLogin === '1');
            } else if (![401, 403].includes(cfgRes.status)) {
              throw new Error(`检查 aTrust 门户异常（HTTP ${cfgRes.status}）`);
            }
          } catch (err) {
            portalError = err;
          }
          if (portalError && !hasAcademicToken(s)) throw portalError;
          let online = false;
          if (portalOnline || hasAcademicToken(s)) {
            try {
              await ensureWebProxyToken(s);
              online = true;
            } catch (err) {
              if (err?.message !== 'VPN_EXPIRED') throw err;
              s.gwJar.remove('sdp_user_token');
            }
          }
          sendJson(res, 200, {
            online,
            hasWebProxy: online,
            hasPortal: s.gwJar.has('sid') && s.gwJar.has('sid.sig'),
            username: s.username
          });
          return;
        }

        if (urlPath === '/__atrust/logout' && method === 'POST') {
          const cookies = parseCookiesFromRequest(req);
          const sid = cookies.find((c) => c.name === SESSION_COOKIE)?.value || '';
          const s = sid ? sessions.get(sid) : null;
          if (sid) sessions.delete(sid);
          if (s && (s.gwJar.has('sid') || s.gwJar.has('sdp_user_token'))) {
            try {
              const traceId = s.gwJar.get('straceid') || crypto.randomBytes(8).toString('hex');
              const { res: cfgRes, buf: cfgBuf } = await upstreamFetch(
                s,
                `${portalOrigin}/passport/v1/public/authConfig?mod=1&clientType=${BROWSER_CLIENT_TYPE}&platform=Windows&lang=zh-CN`,
                { headers: { 'x-sdp-traceid': traceId, Referer: `${portalOrigin}/portal/shortcut.html` } }
              );
              let csrf = cfgRes.headers.get('x-csrf-token') || '';
              try {
                csrf = JSON.parse(cfgBuf.toString('utf8'))?.data?.csrfToken || csrf;
              } catch {
                // 忽略
              }
              await upstreamFetch(
                s,
                `${portalOrigin}/passport/v1/auth/logout?clientType=${BROWSER_CLIENT_TYPE}&platform=Windows&lang=zh-CN`,
                {
                  method: 'POST',
                  headers: {
                    'Content-Type': 'application/json;charset=UTF-8',
                    'x-csrf-token': csrf,
                    'x-sdp-traceid': traceId,
                    Origin: portalOrigin,
                    Referer: `${portalOrigin}/portal/shortcut.html`
                  },
                  body: '{}'
                }
              );
            } catch {
              // 尽力通知上游门户退出，失败不影响清理本地会话
            }
            s.authenticated = false;
            s.mfa = null;
            s.challenge = null;
            s.gwJar.clear();
            s.casJar.clear();
          }
          res.setHeader('Set-Cookie', formatSessionCookie('', 0, req));
          sendJson(res, 200, { ok: true });
          return;
        }

        sendJson(res, 404, { error: '未知的 aTrust 接口' });
      } catch (err) {
        const status = Number(err?.statusCode) || 502;
        sendJson(res, status, { error: err?.message === 'VPN_EXPIRED' ? '未能取得教务通票，请检查 aTrust 连接后重试' : (err?.message || 'aTrust 代理请求失败') });
      }
      return;
    }

    // 2. aTrust 目标下的 `/academic/*` 与 `/homepage/*` 转发（严格斜杠边界匹配）
    const rawBase = req.headers[ACADEMIC_BASE_HEADER];
    if (isATrustTargetHeader(rawBase) && PROXY_PATH_RE.test(urlPath)) {
      const prefix = HOMEPAGE_PATH_RE.test(urlPath) ? '/homepage' : '/academic';
      try {
        await proxyATrustRequest(req, res, prefix);
      } catch (err) {
        const status = Number(err?.statusCode) || 502;
        sendJson(res, status, { error: status === 413 ? err.message : `经 aTrust 访问上游失败：${err?.message || err}` });
      }
      return;
    }

    return next();
  };
}
