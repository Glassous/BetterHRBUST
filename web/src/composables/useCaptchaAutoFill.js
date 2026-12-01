import { ref } from 'vue';
import { academicApi } from '@/services/academic/api.js';
import { aiReadiness, loadAiConfig, supportsVision } from '@/services/ai/config.js';
import { solveCaptchaWithRetry } from '@/services/ai/captchaSolver.js';

/**
 * 仅在手动进入登录页 / 重新登录卡片时，按配置自动识别并填充验证码（最多 3 次）。
 */
export function useCaptchaAutoFill({
  form,
  prepareAccount,
  onCaptchaImage,
  onLoadingChange,
  onError
}) {
  const autoFillingCaptcha = ref(false);
  const autoFillHint = ref('');
  let abortController = null;

  function cancelAutoFill() {
    if (abortController) {
      abortController.abort();
      abortController = null;
    }
    autoFillingCaptcha.value = false;
  }

  async function initCaptchaWithAutoFill(fallbackRefresh) {
    cancelAutoFill();
    let view;
    try {
      view = await loadAiConfig();
    } catch {
      return fallbackRefresh();
    }

    if (!view?.config?.auto_fill_captcha || !aiReadiness(view).ready || !supportsVision(view.config)) {
      return fallbackRefresh();
    }

    const controller = new AbortController();
    abortController = controller;
    autoFillingCaptcha.value = true;
    autoFillHint.value = '正在调用 AI 自动识别验证码…';
    onLoadingChange?.(true);

    try {
      await prepareAccount?.();
      const result = await solveCaptchaWithRetry({
        view,
        signal: controller.signal,
        shouldStop: () => form.captcha.trim().length > 0,
        verifyCaptcha: (code) => academicApi.checkCaptcha(code),
        fetchCaptcha: async () => {
          onLoadingChange?.(true);
          const data = await academicApi.loadCaptchaImageData();
          onCaptchaImage?.(data.objectUrl);
          onLoadingChange?.(false);
          return data;
        }
      });

      if (controller.signal.aborted) return;
      if (result.success && !form.captcha.trim()) {
        form.captcha = result.code;
        autoFillHint.value = '已通过 AI 自动填充验证码';
      } else if (!result.success && !form.captcha.trim()) {
        autoFillHint.value = 'AI 自动识别失败（已尝试 5 次），请手动输入';
      } else {
        autoFillHint.value = '';
      }
    } catch (err) {
      if (!controller.signal.aborted) {
        onError?.(err);
        autoFillHint.value = 'AI 自动识别失败，请手动输入';
      }
    } finally {
      onLoadingChange?.(false);
      if (abortController === controller) {
        abortController = null;
      }
      autoFillingCaptcha.value = false;
    }
  }

  return {
    autoFillingCaptcha,
    autoFillHint,
    cancelAutoFill,
    initCaptchaWithAutoFill
  };
}
