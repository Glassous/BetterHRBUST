/**
 * 运行环境判定（模块求值时一次性确定）
 *
 * 桌面端已迁移为独立的 mygo 原生客户端，网页端只保留两种运行环境：
 *  - 油猴：GM_getValue / GM_setValue / GM_deleteValue 可用；
 *  - Web：以上皆无。
 */

export const isUserscript =
  typeof GM_getValue === 'function' &&
  typeof GM_setValue === 'function' &&
  typeof GM_deleteValue === 'function';
