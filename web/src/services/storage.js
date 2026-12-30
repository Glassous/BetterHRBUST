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

// Use checked operations for academic cache commits (and portable restore).
// Ordinary preferences can retain their existing best-effort storage behavior.
export function storageGetItemStrict(key) {
  return MODE === 'gm' ? gmGet(key) : localStorage.getItem(key);
}

export function storageSetItemChecked(key, value) {
  if (MODE === 'gm') gmSet(key, value);
  else localStorage.setItem(key, value);
  if (storageGetItemStrict(key) !== value) throw new Error('本机未能保存数据');
}

export function storageRemoveItemChecked(key) {
  if (MODE === 'gm') gmRemove(key);
  else localStorage.removeItem(key);
  if (storageGetItemStrict(key) !== null) throw new Error('本机未能删除数据');
}

/** Across the existing local/GM keys, commit a logical pair together; restore
 * earlier values when one of the writes fails. No success is published unless
 * every new value can be read back. A browser cannot promise a cross-key atomic
 * transaction on crash, so keep the existing schema and report rollback failure.
 */
export function storageWriteBatchChecked(entries, access = {
  get: storageGetItemStrict, set: storageSetItemChecked, remove: storageRemoveItemChecked
}) {
  let old;
  try { old = entries.map(([key]) => [key, access.get(key)]); }
  catch (error) { throw new Error('本机缓存保存失败：无法读取原缓存', { cause: error }); }
  const attempted = [];
  try {
    entries.forEach(([key, value], index) => {
      if (old[index][1] === value) return;
      attempted.push(old[index]);
      access.set(key, value);
    });
  } catch (error) {
    let restored = true;
    for (const [key, value] of attempted.reverse()) {
      try {
        if (access.get(key) === value) continue;
        if (value === null) access.remove(key);
        else access.set(key, value);
      } catch {
        restored = false;
      }
    }
    throw new Error(restored ? '本机缓存保存失败' : '本机缓存保存失败，无法完整恢复原缓存，请重新同步', { cause: error });
  }
}
