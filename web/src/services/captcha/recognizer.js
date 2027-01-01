/**
 * 内嵌验证码识别器：字节 → 4 位数字。
 *
 * 零依赖、零出网：权重随应用打包（shared/captcha-cnn-v1.json），推理在本机完成。
 * 替代原先调用云端视觉模型的 recognizeCaptchaFromDataUrl。
 */

import modelJson from '../../../../shared/captcha-cnn-v1.json';
import { prepareModel, forward, decodeResult } from './inference.js';
import { decodeToInput } from './preprocess.js';

export const MAX_CAPTCHA_ATTEMPTS = 5;
/** 任一字符头的 softmax 最大概率低于此值视为不可信，让重试循环换一张 */
export const MIN_CONFIDENCE = 0.6;

let prepared = null;

function model() {
  if (!prepared) prepared = prepareModel(modelJson);
  return prepared;
}

/**
 * 识别一张验证码图片。
 * @param {ArrayBuffer|Uint8Array} bytes 原始 JPEG/PNG/GIF 字节
 * @returns {Promise<{code: string, confidence: number}>} code 为空串表示置信度不足
 */
export async function recognizeCaptcha(bytes) {
  const m = model();
  const x = await decodeToInput(bytes, m.input);
  const { probs } = forward(m, x);
  return decodeResult(probs, m.classes, MIN_CONFIDENCE);
}

/** 同步版：调用方已经拿到归一化灰度向量时使用（Node 测试、黄金向量） */
export function recognizeFromInput(x) {
  const m = model();
  const { probs } = forward(m, x);
  return decodeResult(probs, m.classes, MIN_CONFIDENCE);
}

/**
 * 最多尝试 maxAttempts 次拉取并识别验证码，每次都用教务的 checkCaptcha 做服务端校验。
 *
 * @param {object} options
 * @param {() => Promise<{objectUrl: string, buffer: ArrayBuffer}>} options.fetchCaptcha
 * @param {(code: string) => Promise<boolean>} [options.verifyCaptcha] 返回 false 时继续重试
 * @param {number} [options.maxAttempts=5]
 * @param {AbortSignal} [options.signal]
 * @param {() => boolean} [options.shouldStop] 返回 true 时立即中止
 * @returns {Promise<{success: boolean, code: string, objectUrl: string, error?: string}>}
 */
export async function solveCaptchaWithRetry({
  fetchCaptcha,
  verifyCaptcha,
  maxAttempts = MAX_CAPTCHA_ATTEMPTS,
  signal,
  shouldStop
} = {}) {
  const stopped = () => signal?.aborted || shouldStop?.() || false;
  let lastError = '验证码识别失败';
  let lastObjectUrl = '';
  for (let attempt = 1; attempt <= maxAttempts; attempt += 1) {
    if (stopped()) return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
    try {
      const captcha = await fetchCaptcha();
      lastObjectUrl = captcha?.objectUrl || '';
      if (stopped()) return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
      const { code } = await recognizeCaptcha(captcha?.buffer);
      if (stopped()) return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
      if (!code) {
        lastError = '验证码识别置信度不足';
        continue;
      }
      if (verifyCaptcha) {
        const valid = await verifyCaptcha(code);
        if (!valid) {
          lastError = '验证码校验未通过';
          continue;
        }
      }
      return { success: true, code, objectUrl: lastObjectUrl };
    } catch (err) {
      if (stopped()) return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
      lastError = err?.message || '验证码识别失败';
    }
  }
  return { success: false, code: '', objectUrl: lastObjectUrl, error: lastError };
}
