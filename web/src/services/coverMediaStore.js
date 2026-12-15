/**
 * 概览页动态封面媒体存储（IndexedDB）。
 * 静态图片继续存放在原 localStorage dataURL；动图 / 视频原始 Blob 体积较大，放进 IndexedDB，
 * 失败时安全降级（返回 null），不阻塞页面。
 */
const DB_NAME = 'better_hrbust_media';
const STORE_NAME = 'cover_media';
const DB_VERSION = 1;
const RECORD_KEY = 'cover';

function openDb() {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('indexedDB unavailable'));
      return;
    }
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME);
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('indexedDB open failed'));
  });
}

async function withStore(mode, action) {
  const db = await openDb();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, mode);
      const store = tx.objectStore(STORE_NAME);
      const request = action(store);
      tx.oncomplete = () => resolve(request?.result);
      tx.onerror = () => reject(tx.error || new Error('indexedDB transaction failed'));
      tx.onabort = () => reject(tx.error || new Error('indexedDB transaction aborted'));
    });
  } finally {
    db.close?.();
  }
}

export async function putCoverMedia(blob, meta = {}) {
  if (!blob) return false;
  try {
    await withStore('readwrite', store => store.put({ blob, meta, savedAt: Date.now() }, RECORD_KEY));
    return true;
  } catch {
    return false;
  }
}

export async function getCoverMedia() {
  try {
    const record = await withStore('readonly', store => store.get(RECORD_KEY));
    if (!record || !(record.blob instanceof Blob)) return null;
    return record;
  } catch {
    return null;
  }
}

export async function deleteCoverMedia() {
  try {
    await withStore('readwrite', store => store.delete(RECORD_KEY));
    return true;
  } catch {
    return false;
  }
}
