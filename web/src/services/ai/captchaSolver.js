/**
 * AI 验证码识别服务
 *
 * 复用 chatStream 通道（桌面端走 `/__app/ai/chat`，Web/油猴直连配置的端点），
 * 需要模型支持图片输入（supportsVision）。
 */

import { chatStream } from './client.js';
import { aiReadiness, loadAiConfig, supportsVision } from './config.js';

export const MAX_CAPTCHA_ATTEMPTS = 5;

const CAPTCHA_SYSTEM_PROMPT =
  '你是一个验证码识别助手。图片中的验证码一定是 4 位纯数字（0-9），绝对没有字母、汉字或其他符号。请只输出这 4 位数字本身，不要输出任何标点、空格、解释或 Markdown。';

/**
 * 从模型返回文本中提取 4 位纯数字验证码；不符合格式则返回空串。
 * @param {string} raw
 * @returns {string}
 */
export function extractCaptchaCode(raw) {
  const cleaned = String(raw || '').replace(/[`*\s\-_.,，。:：'"“”‘’]/g, '');
  if (/^\d{4}$/.test(cleaned)) {
    return cleaned;
  }
  const match = /\d{4}/.exec(cleaned);
  return match ? match[0] : '';
}

/**
 * 调用 AI 识别单张验证码 DataURL。
 *
 * @param {string} dataUrl
 * @param {object} [options]
 * @param {object} [options.view] 已加载的 AI 配置视图
 * @param {AbortSignal} [options.signal]
 * @returns {Promise<string>} 4 位验证码
 */
export async function recognizeCaptchaFromDataUrl(dataUrl, { view, signal } = {}) {
  if (!dataUrl || !String(dataUrl).startsWith('data:image/')) {
    throw new Error('验证码图片数据无效');
  }
  const resolvedView = view || (await loadAiConfig());
  const state = aiReadiness(resolvedView);
  if (!state.ready) {
    throw new Error(state.reason);
  }
  if (!supportsVision(resolvedView.config)) {
    throw new Error('当前 AI 模型不支持图片上传（仅支持视觉识别 API，如 DeepSeek 官方 deepseek-flash）');
  }

  const { message } = await chatStream({
    view: resolvedView,
    messages: [
      { role: 'system', content: CAPTCHA_SYSTEM_PROMPT },
      {
        role: 'user',
        content: [
          { type: 'text', text: '请识别图中的 4 位纯数字验证码（仅包含 0-9，没有字母和符号），只返回 4 位数字。' },
          { type: 'image_url', image_url: { url: dataUrl } }
        ]
      }
    ],
    tools: [],
    temperature: 0,
    signal
  });

  const code = extractCaptchaCode(message?.content || '');
  if (!code) {
    throw new Error('AI 未返回有效的 4 位数字验证码');
  }
  return code;
}

/**
 * 最多尝试 maxAttempts 次拉取并识别验证码。
 *
 * @param {object} options
 * @param {() => Promise<{objectUrl: string, dataUrl: string}>} options.fetchCaptcha
 * @param {(code: string) => Promise<boolean>} [options.verifyCaptcha] 可选前置校验（返回 false 时继续重试）
 * @param {object} [options.view]
 * @param {number} [options.maxAttempts=5]
 * @param {AbortSignal} [options.signal]
 * @param {() => boolean} [options.shouldStop] 返回 true 时立即中止
 * @returns {Promise<{success: boolean, code: string, objectUrl: string, error?: string}>}
 */
export async function solveCaptchaWithRetry({
  fetchCaptcha,
  verifyCaptcha,
  view,
  maxAttempts = MAX_CAPTCHA_ATTEMPTS,
  signal,
  shouldStop
} = {}) {
  const resolvedView = view || (await loadAiConfig());
  const state = aiReadiness(resolvedView);
  if (!state.ready) {
    return { success: false, code: '', objectUrl: '', error: state.reason };
  }
  if (!supportsVision(resolvedView.config)) {
    return {
      success: false,
      code: '',
      objectUrl: '',
      error: '当前 AI 模型不支持图片上传（仅支持视觉识别 API，如 DeepSeek）'
    };
  }

  let lastError = '验证码识别失败';
  let lastObjectUrl = '';
  for (let attempt = 1; attempt <= maxAttempts; attempt += 1) {
    if (signal?.aborted || shouldStop?.()) {
      return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
    }
    try {
      const captcha = await fetchCaptcha();
      lastObjectUrl = captcha?.objectUrl || '';
      if (signal?.aborted || shouldStop?.()) {
        return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
      }
      const code = await recognizeCaptchaFromDataUrl(captcha?.dataUrl, {
        view: resolvedView,
        signal
      });
      if (signal?.aborted || shouldStop?.()) {
        return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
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
      if (signal?.aborted || shouldStop?.()) {
        return { success: false, code: '', objectUrl: lastObjectUrl, error: '已取消' };
      }
      lastError = err?.message || '验证码识别失败';
    }
  }
  return { success: false, code: '', objectUrl: lastObjectUrl, error: lastError };
}
