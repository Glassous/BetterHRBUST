/**
 * 封面图片处理与裁切工具。
 * 纯函数部分可被 Node 测试直接 import；compressImageFile / computeSeedFromDataUrl
 * 仅在浏览器环境调用（内部才访问 Image / document / URL）。
 */
import { extractSeedColorFromPixels } from './coverColor.js';

export const DEFAULT_COVER_CROP = Object.freeze({ x: 0.5, y: 0.5, zoom: 1 });
export const COVER_ZOOM_MIN = 1;
export const COVER_ZOOM_MAX = 4;
export const COVER_MAX_EDGE = 1920;
export const COVER_JPEG_QUALITY = 0.82;
export const FALLBACK_COVER_SEED = '#6366f1';

function clamp(value, min, max) {
  const num = Number(value);
  if (!Number.isFinite(num)) return min;
  return Math.min(max, Math.max(min, num));
}

export function normalizeCoverCrop(raw) {
  if (!raw || typeof raw !== 'object') return { ...DEFAULT_COVER_CROP };
  return {
    x: clamp(raw.x, 0, 1),
    y: clamp(raw.y, 0, 1),
    zoom: clamp(raw.zoom, COVER_ZOOM_MIN, COVER_ZOOM_MAX)
  };
}

export function parseCoverCrop(raw) {
  if (raw && typeof raw === 'object') return normalizeCoverCrop(raw);
  if (typeof raw !== 'string' || !raw.trim()) return { ...DEFAULT_COVER_CROP };
  try {
    return normalizeCoverCrop(JSON.parse(raw));
  } catch {
    return { ...DEFAULT_COVER_CROP };
  }
}

export function serializeCoverCrop(crop) {
  const normalized = normalizeCoverCrop(crop);
  return JSON.stringify({
    x: Math.round(normalized.x * 1000) / 1000,
    y: Math.round(normalized.y * 1000) / 1000,
    zoom: Math.round(normalized.zoom * 1000) / 1000
  });
}

/**
 * 封面展示裁切：object-position 决定焦点，scale 实现缩放，transform-origin 锚定焦点。
 * 预览与顶部展示共用同一套样式，保证所见即所得。
 */
export function coverImageStyle(crop) {
  const normalized = normalizeCoverCrop(crop);
  const x = `${(normalized.x * 100).toFixed(2)}%`;
  const y = `${(normalized.y * 100).toFixed(2)}%`;
  const position = `${x} ${y}`;
  return {
    objectPosition: position,
    transform: `scale(${normalized.zoom.toFixed(4)})`,
    transformOrigin: position
  };
}

/** 拖动预览平移（dx/dy 为指针位移，容器尺寸用于归一化） */
export function panCoverCrop(crop, dx, dy, width, height) {
  const base = normalizeCoverCrop(crop);
  const w = Math.max(1, Number(width) || 1);
  const h = Math.max(1, Number(height) || 1);
  return {
    x: clamp(base.x - (Number(dx) || 0) / w, 0, 1),
    y: clamp(base.y - (Number(dy) || 0) / h, 0, 1),
    zoom: base.zoom
  };
}

export function zoomCoverCrop(crop, factor) {
  const base = normalizeCoverCrop(crop);
  const f = Number(factor);
  const safe = Number.isFinite(f) && f > 0 ? f : 1;
  return {
    x: base.x,
    y: base.y,
    zoom: clamp(base.zoom * safe, COVER_ZOOM_MIN, COVER_ZOOM_MAX)
  };
}

function extractSeedFromImageElement(image) {
  try {
    const size = 48;
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return FALLBACK_COVER_SEED;
    ctx.fillStyle = '#0c182b';
    ctx.fillRect(0, 0, size, size);
    ctx.drawImage(image, 0, 0, size, size);
    const data = ctx.getImageData(0, 0, size, size).data;
    return extractSeedColorFromPixels(data, FALLBACK_COVER_SEED);
  } catch {
    return FALLBACK_COVER_SEED;
  }
}

/**
 * 选择图片文件：按最大边 ~1920 缩放并导出 JPEG dataURL，同时提取种子色。
 * @param {File} file
 * @returns {Promise<{ dataUrl: string, width: number, height: number, seed: string }>}
 */
export function compressImageFile(file, options = {}) {
  const maxEdge = Math.max(64, Number(options.maxEdge) || COVER_MAX_EDGE);
  const quality = clamp(options.quality ?? COVER_JPEG_QUALITY, 0.3, 0.98);
  return new Promise((resolve, reject) => {
    if (!file) {
      reject(new Error('未选择图片'));
      return;
    }
    if (file.type && !String(file.type).startsWith('image/')) {
      reject(new Error('请选择图片文件'));
      return;
    }
    const objectUrl = URL.createObjectURL(file);
    const image = new Image();
    image.decoding = 'async';
    image.onload = () => {
      try {
        const srcWidth = image.naturalWidth || image.width || 1;
        const srcHeight = image.naturalHeight || image.height || 1;
        const ratio = Math.min(1, maxEdge / Math.max(srcWidth, srcHeight));
        const width = Math.max(1, Math.round(srcWidth * ratio));
        const height = Math.max(1, Math.round(srcHeight * ratio));
        const seed = extractSeedFromImageElement(image);
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          reject(new Error('当前浏览器不支持图片处理'));
          return;
        }
        ctx.fillStyle = '#0c182b';
        ctx.fillRect(0, 0, width, height);
        ctx.imageSmoothingEnabled = true;
        ctx.imageSmoothingQuality = 'high';
        ctx.drawImage(image, 0, 0, width, height);
        const dataUrl = canvas.toDataURL('image/jpeg', quality);
        if (!dataUrl || !dataUrl.startsWith('data:image/')) {
          reject(new Error('图片编码失败'));
          return;
        }
        resolve({ dataUrl, width, height, seed });
      } catch (error) {
        reject(error instanceof Error ? error : new Error('图片处理失败'));
      } finally {
        URL.revokeObjectURL(objectUrl);
      }
    };
    image.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      reject(new Error('无法读取该图片'));
    };
    image.src = objectUrl;
  });
}

/** 从已有封面 dataURL 提取种子色（用于历史数据补齐） */
export function computeSeedFromDataUrl(dataUrl) {
  return new Promise(resolve => {
    if (typeof document === 'undefined' || typeof Image === 'undefined' || !dataUrl) {
      resolve(FALLBACK_COVER_SEED);
      return;
    }
    const image = new Image();
    image.decoding = 'async';
    image.onload = () => resolve(extractSeedFromImageElement(image));
    image.onerror = () => resolve(FALLBACK_COVER_SEED);
    image.src = dataUrl;
  });
}
