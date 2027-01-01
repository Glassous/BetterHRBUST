/**
 * 登录辅助开关（独立于 AI 设置）。
 *
 * 验证码识别在本机由内嵌模型完成，不需要 API key、不出网，所以「自动填充验证码」
 * 不再挂在 AI 设置下、也不再要求先配好云端模型。默认开启。
 * 「静默登录」会用已保存的密码自动提交，仍默认关闭、需要用户显式打开。
 *
 * 历史：这两个开关原本住在 better_hrbust_ai_config 里（且默认都是 false）。
 * 首次读取时把旧的 silent_login 值迁过来，避免用户升级后静默登录悄悄失效。
 */

import { storageGetItem, storageSetItem, storageRemoveItem } from '@/services/storage.js';

const KEY = 'better_hrbust_login_assist';
const LEGACY_AI_KEY = 'better_hrbust_ai_config';

export const DEFAULT_LOGIN_ASSIST = Object.freeze({
  autoFillCaptcha: true,
  silentLogin: false
});

function parse(raw) {
  let parsed = {};
  if (raw) {
    try {
      parsed = JSON.parse(raw) || {};
    } catch {
      parsed = {};
    }
  }
  return {
    autoFillCaptcha: typeof parsed.auto_fill_captcha === 'boolean' ? parsed.auto_fill_captcha : DEFAULT_LOGIN_ASSIST.autoFillCaptcha,
    silentLogin: parsed.silent_login === true
  };
}

/** 读取开关；首次调用时从旧 AI 配置迁移 silent_login */
export function loadLoginAssist() {
  const raw = storageGetItem(KEY);
  if (raw !== null && raw !== undefined && raw !== '') {
    return parse(raw);
  }
  // 迁移：旧 AI 配置里若用户显式开过静默登录，保留这个选择
  let legacy;
  try {
    legacy = JSON.parse(storageGetItem(LEGACY_AI_KEY) || 'null');
  } catch {
    legacy = null;
  }
  const migrated = {
    autoFillCaptcha: DEFAULT_LOGIN_ASSIST.autoFillCaptcha,
    silentLogin: !!(legacy && legacy.silent_login === true)
  };
  // 直接落盘，不要走 saveLoginAssist（它在键不存在时会回调 loadLoginAssist）
  storageSetItem(KEY, JSON.stringify({
    auto_fill_captcha: migrated.autoFillCaptcha,
    silent_login: migrated.silentLogin
  }));
  return migrated;
}

/** 局部更新（缺省字段不改）。键不存在时先拿到迁移后的当前值，再整体写回。 */
export function saveLoginAssist(patch) {
  const raw = storageGetItem(KEY);
  const current = raw ? parse(raw) : loadLoginAssist();
  const next = { ...current, ...patch };
  storageSetItem(KEY, JSON.stringify({
    auto_fill_captcha: !!next.autoFillCaptcha,
    silent_login: !!next.silentLogin
  }));
  return next;
}

export function resetLoginAssist() {
  storageRemoveItem(KEY);
  return { ...DEFAULT_LOGIN_ASSIST };
}
