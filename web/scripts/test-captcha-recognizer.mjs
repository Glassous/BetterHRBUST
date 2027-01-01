import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

// 用黄金向量验证 Web 端 JS 前向与训练侧 Python int8 参考实现一致。
// 黄金向量里存的是灰度 Uint8（绕开各端 JPEG 解码器差异），这里自己算 (255-L)/255。

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const golden = JSON.parse(fs.readFileSync(path.join(__dirname, '../../shared/parity/captcha-recognize.json'), 'utf8'));
const modelPath = path.join(__dirname, '../../shared/captcha-cnn-v1.json');
const model = JSON.parse(fs.readFileSync(modelPath, 'utf8'));
const modelRaw = fs.readFileSync(modelPath, 'utf8');

// 三端副本必须与 shared/ 逐字节一致：Go 走 go:embed、Android 走 assets，漂移会让三端识别结果不同。
for (const [label, rel] of [
  ['core/captcha (Go)', '../../core/captcha/captcha-cnn-v1.json'],
  ['android assets', '../../android/app/src/main/assets/captcha-cnn-v1.json']
]) {
  const copy = fs.readFileSync(path.join(__dirname, rel), 'utf8');
  assert.equal(copy, modelRaw, `${label} 副本与 shared/captcha-cnn-v1.json 不一致，请重新复制`);
}
// 黄金向量必须是用当前这份模型生成的
assert.equal(golden.model, 'captcha-cnn-v1.json', 'golden vectors should be generated from the deployed model');

// inference.js 是纯 ESM、无别名依赖，可以直接 import。
// 它用全局 atob（Node 16+ 自带）。
const { prepareModel, forward, decodeResult } = await import('../src/services/captcha/inference.js');
const { rgbaToInput } = await import('../src/services/captcha/preprocess.js');

const prepared = prepareModel(model);
assert.equal(golden.vectors.length > 0, true, 'golden vectors should not be empty');

let matched = 0;
let labelHits = 0;
const TOL = 1e-5;
for (const v of golden.vectors) {
  assert.equal(v.gray.length, golden.width * golden.height, `${v.file}: gray length`);
  // 预处理规则：(255 - L) / 255
  const x = new Float32Array(v.gray.length);
  for (let i = 0; i < v.gray.length; i += 1) x[i] = (255 - v.gray[i]) / 255;

  const { probs } = forward(prepared, x);
  assert.equal(probs.length, 4, `${v.file}: should have 4 heads`);
  for (const p of probs) {
    assert.equal(p.length, 10, `${v.file}: each head has 10 classes`);
    let sum = 0;
    for (const v2 of p) sum += v2;
    assert.ok(Math.abs(sum - 1) < 1e-4, `${v.file}: softmax sums to 1, got ${sum}`);
  }
  const { code } = decodeResult(probs, prepared.classes, 0);
  // 与 Python 参考实现的 expected 逐字符一致（容差只影响概率，不影响 argmax）
  if (code === v.expected) matched += 1;
  if (code === v.label) labelHits += 1;
}

// 所有黄金向量的 argmax 必须与参考实现完全一致——这是三端一致性的根本
assert.equal(matched, golden.vectors.length,
  `JS forward must match reference argmax on every vector (${matched}/${golden.vectors.length})`);

// rgbaToInput 与手算 (255-L)/255 一致（取第一张的 gray 造一份 RGBA）
{
  const v = golden.vectors[0];
  const rgba = new Uint8ClampedArray(v.gray.length * 4);
  for (let i = 0; i < v.gray.length; i += 1) {
    // 造一个灰度 RGB，使 round(0.299R+0.587G+0.114B) === gray[i]
    rgba[i * 4] = v.gray[i];
    rgba[i * 4 + 1] = v.gray[i];
    rgba[i * 4 + 2] = v.gray[i];
    rgba[i * 4 + 3] = 255;
  }
  const viaRgba = rgbaToInput(rgba, golden.width, golden.height);
  for (let i = 0; i < v.gray.length; i += 1) {
    assert.ok(Math.abs(viaRgba[i] - (255 - v.gray[i]) / 255) < 1e-6, `rgbaToInput[${i}]`);
  }
}

// 权重长度校验：改坏 base64 必须抛错
{
  const bad = JSON.parse(JSON.stringify(model));
  bad.layers[0].w_b64 = bad.layers[0].w_b64.slice(0, 8);
  assert.throws(() => prepareModel(bad), /权重长度不符/);
}

console.log(`test-captcha-recognizer.mjs: ${golden.vectors.length} vectors, JS==reference argmax, ${labelHits}/${golden.vectors.length} match label`);
