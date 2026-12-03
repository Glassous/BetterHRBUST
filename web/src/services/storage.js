/**
 * 平台存储门面（localStorage 同语义子集：字符串键值）
 *
 * 两个构建目标共用同一份业务代码，持久化位置按运行环境自动选择：
 *
 * 1. 油猴（GM_getValue/GM_setValue/GM_deleteValue 可用）→ 扩展存储。
 *    与页面源解耦：用户清理教务站点数据、站点自身换 localStorage 键空间
 *    都不会丢缓存；GM API 是同步的，行为与 localStorage 完全一致。
 *
 * 2. Web（默认）→ localStorage 直通。
 *
 * 桌面端已迁移为独立的 mygo 原生客户端，不再复用本模块。
 */

const hasGM =
  typeof GM_getValue === 'function' &&
  typeof GM_setValue === 'function' &&
  typeof GM_deleteValue === 'function';

const MODE = hasGM ? 'gm' : 'local';

function gmGet(key) {
  const value = GM_getValue(key, null);
  return typeof value === 'string' ? value : null;
}

function gmSet(key, value) {
  GM_setValue(key, value);
}

function gmRemove(key) {
  GM_deleteValue(key);
}

/** 读取字符串值，不存在返回 null（与 localStorage.getItem 一致） */
export function storageGetItem(key) {
  if (MODE === 'gm') return gmGet(key);
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

/** 写入字符串值（非字符串统一转字符串，与 localStorage.setItem 一致） */
export function storageSetItem(key, value) {
  const text = typeof value === 'string' ? value : String(value);
  if (MODE === 'gm') {
    gmSet(key, text);
    return;
  }
  try {
    localStorage.setItem(key, text);
  } catch {
    // 存储配额不足时静默忽略，不影响内存态
  }
}

/** 删除键（不存在时为无操作，与 localStorage.removeItem 一致） */
export function storageRemoveItem(key) {
  if (MODE === 'gm') {
    gmRemove(key);
    return;
  }
  try {
    localStorage.removeItem(key);
  } catch {
    // 忽略
  }
}
