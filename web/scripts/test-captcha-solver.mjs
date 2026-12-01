import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const solverSource = fs.readFileSync(
  path.join(__dirname, '../src/services/ai/captchaSolver.js'),
  'utf8'
);

// 提取纯函数 extractCaptchaCode 在沙箱中验证，不依赖 Vite `@/` 别名解析
const fnMatch = /export function extractCaptchaCode\(raw\)\s*\{[\s\S]*?\n\}/.exec(solverSource);
assert.ok(fnMatch, 'extractCaptchaCode function should exist in captchaSolver.js');
const sandbox = {};
vm.runInNewContext(fnMatch[0].replace(/^export\s+/, ''), sandbox);
const { extractCaptchaCode } = sandbox;

assert.equal(extractCaptchaCode('0987'), '0987');
assert.equal(extractCaptchaCode('`1234`'), '1234');
assert.equal(extractCaptchaCode('验证码是: 4567。'), '4567');
assert.equal(extractCaptchaCode('aB3d'), '');
assert.equal(extractCaptchaCode('无法识别'), '');
assert.equal(extractCaptchaCode('123'), '');
assert.ok(solverSource.includes('MAX_CAPTCHA_ATTEMPTS = 5'), 'MAX_CAPTCHA_ATTEMPTS should be 5');

const configSource = fs.readFileSync(
  path.join(__dirname, '../src/services/ai/config.js'),
  'utf8'
);
assert.ok(configSource.includes('auto_fill_captcha: false'), 'DEFAULT_AI_CONFIG should include auto_fill_captcha');
assert.ok(configSource.includes('silent_login: false'), 'DEFAULT_AI_CONFIG should include silent_login');

console.log('test-captcha-solver.mjs: all assertions passed');
