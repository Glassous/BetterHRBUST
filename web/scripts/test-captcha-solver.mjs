import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

// 登录辅助开关（services/loginAssist.js）的纯逻辑：默认值、旧配置迁移、读写。
// 该模块依赖 @/ 别名的 storage.js，Vite 之外无法直接 import，这里在 vm 沙箱里
// 把它当纯文本执行，并注入一个内存版 storage。

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const source = fs.readFileSync(path.join(__dirname, '../src/services/loginAssist.js'), 'utf8');

function makeStorage(initial = {}) {
  const map = new Map(Object.entries(initial));
  return {
    get: (k) => (map.has(k) ? map.get(k) : null),
    set: (k, v) => map.set(k, String(v)),
    remove: (k) => map.delete(k),
    dump: () => Object.fromEntries(map)
  };
}

function loadModule(storage) {
  const code = source
    .replace(/^import\s+.*$/m, '')
    .replace(/^export\s+/gm, '')
    .concat('\n;({ loadLoginAssist, saveLoginAssist, resetLoginAssist, DEFAULT_LOGIN_ASSIST });');
  const sandbox = {
    storageGetItem: (k) => storage.get(k),
    storageSetItem: (k, v) => storage.set(k, v),
    storageRemoveItem: (k) => storage.remove(k),
    JSON
  };
  return vm.runInNewContext(code, sandbox);
}

// 1) 默认：自动填充开、静默登录关
{
  const m = loadModule(makeStorage());
  const v = m.loadLoginAssist();
  assert.equal(v.autoFillCaptcha, true, 'autoFillCaptcha defaults to true');
  assert.equal(v.silentLogin, false, 'silentLogin defaults to false');
}

// 2) 从旧 AI 配置迁移 silent_login（用户曾显式开过 → 保留）
{
  const st = makeStorage({ better_hrbust_ai_config: JSON.stringify({ silent_login: true, enabled: true }) });
  const m = loadModule(st);
  const v = m.loadLoginAssist();
  assert.equal(v.silentLogin, true, 'legacy silent_login=true migrates');
  assert.equal(v.autoFillCaptcha, true, 'autoFill stays default after migration');
  // 迁移后应落盘，且不再依赖旧键
  const persisted = JSON.parse(st.get('better_hrbust_login_assist'));
  assert.equal(persisted.silent_login, true);
}

// 3) 旧配置里没开静默登录 → 不迁移
{
  const st = makeStorage({ better_hrbust_ai_config: JSON.stringify({ silent_login: false }) });
  const v = loadModule(st).loadLoginAssist();
  assert.equal(v.silentLogin, false);
}

// 4) 新键已存在时以新键为准，旧键被忽略
{
  const st = makeStorage({
    better_hrbust_ai_config: JSON.stringify({ silent_login: true }),
    better_hrbust_login_assist: JSON.stringify({ auto_fill_captcha: false, silent_login: false })
  });
  const v = loadModule(st).loadLoginAssist();
  assert.equal(v.silentLogin, false, 'new key wins over legacy');
  assert.equal(v.autoFillCaptcha, false);
}

// 5) saveLoginAssist 局部更新，不动其他字段
{
  const st = makeStorage();
  const m = loadModule(st);
  m.saveLoginAssist({ silentLogin: true });
  let v = JSON.parse(st.get('better_hrbust_login_assist'));
  assert.equal(v.silent_login, true);
  assert.equal(v.auto_fill_captcha, true, 'autoFill untouched');
  m.saveLoginAssist({ autoFillCaptcha: false });
  v = JSON.parse(st.get('better_hrbust_login_assist'));
  assert.equal(v.silent_login, true, 'silentLogin untouched');
  assert.equal(v.auto_fill_captcha, false);
}

// 6) 源码不再引用 AI 配置开关；识别器常量就位
assert.ok(!/auto_fill_captcha:\s*false/.test(fs.readFileSync(path.join(__dirname, '../src/services/ai/config.js'), 'utf8')),
  'ai/config.js must no longer carry auto_fill_captcha');
assert.ok(!fs.existsSync(path.join(__dirname, '../src/services/ai/captchaSolver.js')),
  'cloud captchaSolver.js must be removed');
const recognizer = fs.readFileSync(path.join(__dirname, '../src/services/captcha/recognizer.js'), 'utf8');
assert.ok(recognizer.includes('MAX_CAPTCHA_ATTEMPTS = 5'), 'MAX_CAPTCHA_ATTEMPTS should be 5');
assert.ok(!recognizer.includes('chatStream'), 'recognizer must not call the cloud');

console.log('test-captcha-solver.mjs: login assist defaults, legacy migration, and recognizer wiring OK');
