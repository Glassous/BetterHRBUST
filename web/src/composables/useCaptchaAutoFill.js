import { ref } from 'vue';
import { academicApi } from '@/services/academic/api.js';
import { loadLoginAssist } from '@/services/loginAssist.js';

/** 最多尝试次数；与识别器模块保持一致（动态 import 避免把模型打进主包） */
const MAX_CAPTCHA_ATTEMPTS = 5;

/**
 * 进入登录页 / 重新登录卡片时，用内嵌模型在本机识别验证码并自动填充。
 * 不需要 API key、不出网；用户在识别完成前手动输入任何字符即中止。
 * 识别器与模型按需动态加载，不进首屏主包。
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
  // 每次发起 / 取消都递增；动态 import 是异步的，用它丢弃过期的加载结果
  let autoFillGeneration = 0;

  function cancelAutoFill() {
    autoFillGeneration += 1;
    if (abortController) {
      abortController.abort();
      abortController = null;
    }
    autoFillingCaptcha.value = false;
  }

  async function initCaptchaWithAutoFill(fallbackRefresh) {
    cancelAutoFill();
    if (!loadLoginAssist().autoFillCaptcha) {
      return fallbackRefresh();
    }

    // 加载识别器期间若被取消或被新一轮调用取代，则放弃本轮
    const generation = ++autoFillGeneration;
    let solveCaptchaWithRetry;
    try {
      ({ solveCaptchaWithRetry } = await import('@/services/captcha/recognizer.js'));
    } catch (err) {
      onError?.(err);
      return fallbackRefresh();
    }
    if (generation !== autoFillGeneration) return;

    const controller = new AbortController();
    abortController = controller;
    autoFillingCaptcha.value = true;
    autoFillHint.value = '正在自动识别验证码…';
    onLoadingChange?.(true);

    try {
      await prepareAccount?.();
      const result = await solveCaptchaWithRetry({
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
        autoFillHint.value = '已自动填充验证码，请核对后登录';
      } else if (!result.success && !form.captcha.trim()) {
        autoFillHint.value = `自动识别失败（已尝试 ${MAX_CAPTCHA_ATTEMPTS} 次），请手动输入`;
      } else {
        autoFillHint.value = '';
      }
    } catch (err) {
      if (!controller.signal.aborted) {
        onError?.(err);
        autoFillHint.value = '自动识别失败，请手动输入';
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
