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

/** 判断 RGBA 像素数据中是否存在透明或半透明像素。 */
export function pixelsHaveTransparency(data, threshold = 250) {
  if (!data || typeof data.length !== 'number') return false;
  for (let i = 3; i < data.length; i += 4) {
    if (data[i] < threshold) return true;
  }
  return false;
}

/** 检测图片（含 GIF/WebP 首帧）是否包含透明像素。 */
export function imageHasTransparency(image) {
  try {
    const size = 64;
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return false;
    ctx.clearRect(0, 0, size, size);
    ctx.drawImage(image, 0, 0, size, size);
    const data = ctx.getImageData(0, 0, size, size).data;
    return pixelsHaveTransparency(data);
  } catch {
    return false;
  }
}

/** 透明图导出 WebP/PNG 以保留透明通道；不透明图导出 JPEG 控制体积。 */
function exportCanvasDataUrl(canvas, quality, transparent) {
  if (!transparent) return canvas.toDataURL('image/jpeg', quality);
  const webp = canvas.toDataURL('image/webp', quality);
  if (webp && webp.startsWith('data:image/webp')) return webp;
  return canvas.toDataURL('image/png');
}

/**
 * 选择图片文件：按最大边 ~1920 缩放并导出 dataURL，同时提取种子色；透明图片保留透明通道。
 * @param {File} file
 * @returns {Promise<{ dataUrl: string, width: number, height: number, seed: string, transparent: boolean }>}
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
        const transparent = imageHasTransparency(image);
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          reject(new Error('当前浏览器不支持图片处理'));
          return;
        }
        if (!transparent) {
          ctx.fillStyle = '#0c182b';
          ctx.fillRect(0, 0, width, height);
        }
        ctx.imageSmoothingEnabled = true;
        ctx.imageSmoothingQuality = 'high';
        ctx.drawImage(image, 0, 0, width, height);
        const dataUrl = exportCanvasDataUrl(canvas, quality, transparent);
        if (!dataUrl || !dataUrl.startsWith('data:image/')) {
          reject(new Error('图片编码失败'));
          return;
        }
        resolve({ dataUrl, width, height, seed, transparent });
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

function srgbToLinear(channel) {
  const c = Math.min(1, Math.max(0, channel));
  return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
}

/**
 * 对齐 Android `Bitmap.courseBackground`：
 * 取封面下方区域平均色，保持色相并把亮度限制在保证白色课程文字可读的范围。
 * 输入平均色为 0..1 的 sRGB 通道。
 */
export function deriveCourseBaseColor(red, green, blue) {
  const r = Math.min(1, Math.max(0, Number(red) || 0));
  const g = Math.min(1, Math.max(0, Number(green) || 0));
  const b = Math.min(1, Math.max(0, Number(blue) || 0));
  const luminance = 0.2126 * srgbToLinear(r) + 0.7152 * srgbToLinear(g) + 0.0722 * srgbToLinear(b);
  const gain = Math.min(0.86, 0.30 / Math.sqrt(Math.max(luminance, 0.001)));
  const base = { r: r * gain, g: g * gain, b: b * gain };
  // Android CourseGlass: tint = Color(base * 0.72, alpha = 0.68)
  const tint = { r: base.r * 0.72, g: base.g * 0.72, b: base.b * 0.72, a: 0.68 };
  const to255 = v => Math.round(Math.min(1, Math.max(0, v)) * 255);
  return {
    base,
    tint,
    baseCss: `rgb(${to255(base.r)}, ${to255(base.g)}, ${to255(base.b)})`,
    tintCss: `rgba(${to255(tint.r)}, ${to255(tint.g)}, ${to255(tint.b)}, ${tint.a})`
  };
}

export const FALLBACK_COURSE_GLASS_TINT = 'rgba(9, 17, 31, 0.68)';

/**
 * 计算封面图在给定画框（整个概览头部含课程预告区域）中的绘制矩形。
 * 与 `coverImageStyle` 的 object-fit: cover + object-position + scale 语义保持一致。
 */
export function coverFrameRect(imageWidth, imageHeight, frameWidth, frameHeight, crop) {
  const iw = Math.max(1, Number(imageWidth) || 1);
  const ih = Math.max(1, Number(imageHeight) || 1);
  const fw = Math.max(1, Number(frameWidth) || 1);
  const fh = Math.max(1, Number(frameHeight) || 1);
  const normalized = normalizeCoverCrop(crop);
  const coverScale0 = Math.max(fw / iw, fh / ih);
  const baseW = iw * coverScale0;
  const baseH = ih * coverScale0;
  const baseX = -(baseW - fw) * normalized.x;
  const baseY = -(baseH - fh) * normalized.y;
  const originX = normalized.x * fw;
  const originY = normalized.y * fh;
  const zoom = normalized.zoom;
  return {
    x: originX + (baseX - originX) * zoom,
    y: originY + (baseY - originY) * zoom,
    w: baseW * zoom,
    h: baseH * zoom
  };
}

/**
 * 采样封面下方区域（与 Android `courseBackground` 相同 10x4 网格）：
 * 采样点位于 frame 的 y = 0.69..0.96 区间，经当前裁切映射回原图像素。
 * `pixels` 为 RGBA 排列（长度 width*height*4）。
 */
export function sampleCourseBaseFromPixels(pixels, width, height, frameWidth, frameHeight, crop) {
  const w = Math.max(1, Number(width) || 1);
  const h = Math.max(1, Number(height) || 1);
  const fw = Math.max(1, Number(frameWidth) || 1);
  const fh = Math.max(1, Number(frameHeight) || 1);
  const rect = coverFrameRect(w, h, fw, fh, crop);
  let red = 0;
  let green = 0;
  let blue = 0;
  let count = 0;
  for (let row = 0; row < 4; row += 1) {
    for (let col = 0; col < 10; col += 1) {
      const frameX = fw * ((col + 0.5) / 10);
      const frameY = fh * (0.69 + row * 0.09);
      const u = (frameX - rect.x) / rect.w;
      const v = (frameY - rect.y) / rect.h;
      if (u < 0 || u > 1 || v < 0 || v > 1) continue;
      const sx = Math.min(w - 1, Math.max(0, Math.floor(u * w)));
      const sy = Math.min(h - 1, Math.max(0, Math.floor(v * h)));
      const idx = (sy * w + sx) * 4;
      const alpha = (pixels[idx + 3] ?? 255) / 255;
      red += (pixels[idx] / 255) * alpha;
      green += (pixels[idx + 1] / 255) * alpha;
      blue += (pixels[idx + 2] / 255) * alpha;
      count += 1;
    }
  }
  if (!count) return deriveCourseBaseColor(0.05, 0.09, 0.17);
  return deriveCourseBaseColor(red / count, green / count, blue / count);
}

/**
 * 从封面 dataURL 采样并派生课程预告毛玻璃颜色（浏览器环境）。
 * 失败或无数据时返回 Android 同色系深色回退值。
 */
export function sampleCourseGlassColors(dataUrl, crop, frameWidth, frameHeight) {
  return new Promise(resolve => {
    if (typeof document === 'undefined' || typeof Image === 'undefined' || !dataUrl) {
      resolve(null);
      return;
    }
    const image = new Image();
    image.decoding = 'async';
    image.onload = () => {
      try {
        const naturalW = image.naturalWidth || image.width || 1;
        const naturalH = image.naturalHeight || image.height || 1;
        const maxSide = 256;
        const ratio = Math.min(1, maxSide / Math.max(naturalW, naturalH));
        const width = Math.max(1, Math.round(naturalW * ratio));
        const height = Math.max(1, Math.round(naturalH * ratio));
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d', { willReadFrequently: true });
        if (!ctx) {
          resolve(null);
          return;
        }
        ctx.drawImage(image, 0, 0, width, height);
        const pixels = ctx.getImageData(0, 0, width, height).data;
        resolve(sampleCourseBaseFromPixels(pixels, width, height, frameWidth, frameHeight, crop));
      } catch {
        resolve(null);
      }
    };
    image.onerror = () => resolve(null);
    image.src = dataUrl;
  });
}

/* ---------------- 动图 / 视频封面 ---------------- */
export const COVER_KINDS = Object.freeze({ STATIC: 'static', ANIMATED: 'animated', VIDEO: 'video' });
export const COVER_PLAYBACK = Object.freeze({ ONCE: 'once', LOOP: 'loop' });
export const COVER_LIMITS = Object.freeze({
  animatedBytes: 30 * 1024 * 1024,
  videoBytes: 100 * 1024 * 1024,
  videoDurationSec: 60
});

export function normalizeCoverKind(raw) {
  const value = String(raw || '').trim().toLowerCase();
  if (value === 'animated') return COVER_KINDS.ANIMATED;
  if (value === 'video') return COVER_KINDS.VIDEO;
  return COVER_KINDS.STATIC;
}

export function normalizeCoverPlayback(raw) {
  return String(raw || '').trim().toLowerCase() === 'once' ? COVER_PLAYBACK.ONCE : COVER_PLAYBACK.LOOP;
}

/** 根据 MIME 与文件名判断封面媒体类型。 */
export function detectCoverKind(mime, fileName) {
  const type = String(mime || '').trim().toLowerCase();
  const ext = String(fileName || '').split('.').pop().toLowerCase();
  if (type.startsWith('video/')) return COVER_KINDS.VIDEO;
  if (['mp4', 'm4v', 'mov', 'webm', '3gp', 'mkv'].includes(ext)) return COVER_KINDS.VIDEO;
  if (type === 'image/gif' || type === 'image/apng') return COVER_KINDS.ANIMATED;
  if (type === 'image/webp') return COVER_KINDS.ANIMATED;
  if (['gif', 'apng', 'webp'].includes(ext)) return COVER_KINDS.ANIMATED;
  return COVER_KINDS.STATIC;
}

export function validateCoverMediaFile(file, kind) {
  if (!file) return '未选择文件';
  const size = Number(file.size) || 0;
  if (kind === COVER_KINDS.ANIMATED && size > COVER_LIMITS.animatedBytes) return '动图文件不能超过 30MB';
  if (kind === COVER_KINDS.VIDEO && size > COVER_LIMITS.videoBytes) return '视频文件不能超过 100MB';
  return '';
}

function canvasToFirstFrame(image, maxEdge, transparent = false) {
  const width = image.naturalWidth || image.width || 1;
  const height = image.naturalHeight || image.height || 1;
  const ratio = Math.min(1, maxEdge / Math.max(width, height));
  const outW = Math.max(1, Math.round(width * ratio));
  const outH = Math.max(1, Math.round(height * ratio));
  const canvas = document.createElement('canvas');
  canvas.width = outW;
  canvas.height = outH;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('当前浏览器不支持图片处理');
  if (!transparent) {
    ctx.fillStyle = '#0c182b';
    ctx.fillRect(0, 0, outW, outH);
  }
  ctx.imageSmoothingEnabled = true;
  ctx.imageSmoothingQuality = 'high';
  ctx.drawImage(image, 0, 0, outW, outH);
  return canvas;
}

export function extractSeedFromCanvas(ctx, width, height, fallback = FALLBACK_COVER_SEED) {
  try {
    const data = ctx.getImageData(0, 0, width, height).data;
    return extractSeedColorFromPixels(data, fallback);
  } catch {
    return fallback;
  }
}

function loadImageFromFile(file) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const image = new Image();
    image.decoding = 'async';
    image.onload = () => resolve({ image, url });
    image.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error('无法读取该图片'));
    };
    image.src = url;
  });
}

function captureVideoFrame(file, maxEdge) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const video = document.createElement('video');
    video.preload = 'auto';
    video.muted = true;
    video.playsInline = true;
    let settled = false;
    const cleanup = () => {
      URL.revokeObjectURL(url);
      video.removeAttribute('src');
      video.load?.();
    };
    const fail = message => {
      if (settled) return;
      settled = true;
      cleanup();
      reject(new Error(message));
    };
    const timer = setTimeout(() => fail('视频加载超时，请更换视频文件'), 20000);
    const finish = () => {
      if (settled) return;
      const duration = Number(video.duration);
      if (Number.isFinite(duration) && duration > COVER_LIMITS.videoDurationSec) {
        clearTimeout(timer);
        fail('视频时长不能超过 60 秒');
        return;
      }
      try {
        const width = video.videoWidth || 1;
        const height = video.videoHeight || 1;
        const ratio = Math.min(1, maxEdge / Math.max(width, height));
        const outW = Math.max(1, Math.round(width * ratio));
        const outH = Math.max(1, Math.round(height * ratio));
        const canvas = document.createElement('canvas');
        canvas.width = outW;
        canvas.height = outH;
        const ctx = canvas.getContext('2d');
        if (!ctx) throw new Error('当前浏览器不支持视频处理');
        ctx.fillStyle = '#0c182b';
        ctx.fillRect(0, 0, outW, outH);
        ctx.drawImage(video, 0, 0, outW, outH);
        const dataUrl = canvas.toDataURL('image/jpeg', COVER_JPEG_QUALITY);
        const seed = extractSeedFromCanvas(ctx, outW, outH);
        settled = true;
        clearTimeout(timer);
        cleanup();
        resolve({ dataUrl, seed });
      } catch (error) {
        clearTimeout(timer);
        fail(error instanceof Error ? error.message : '视频首帧处理失败');
      }
    };
    video.onloadeddata = () => {
      try {
        if (video.currentTime !== 0) video.currentTime = 0;
        else finish();
      } catch {
        finish();
      }
    };
    video.onseeked = finish;
    video.onerror = () => {
      clearTimeout(timer);
      fail('无法解析所选视频');
    };
    video.src = url;
  });
}

/**
 * 统一准备静态图 / 动图 / 视频封面：
 * - 静态图：缩放压缩为 JPEG dataURL；
 * - 动图：保留原始 Blob（供动画播放），同时生成首帧 dataURL 作海报 / 莫奈取色 / 回退；
 * - 视频：保留原始 Blob，生成首帧 poster，校验大小与时长。
 */
export async function prepareCoverMedia(file, options = {}) {
  const maxEdge = Math.max(64, Number(options.maxEdge) || COVER_MAX_EDGE);
  const kind = detectCoverKind(file?.type, file?.name);
  const invalid = validateCoverMediaFile(file, kind);
  if (invalid) throw new Error(invalid);
  if (kind === COVER_KINDS.VIDEO) {
    const frame = await captureVideoFrame(file, maxEdge);
    return { kind, dataUrl: frame.dataUrl, seed: frame.seed, blob: file, transparent: false };
  }
  if (kind === COVER_KINDS.ANIMATED) {
    const { image, url } = await loadImageFromFile(file);
    try {
      const transparent = imageHasTransparency(image);
      const canvas = canvasToFirstFrame(image, maxEdge, transparent);
      const ctx = canvas.getContext('2d');
      const dataUrl = exportCanvasDataUrl(canvas, options.quality ?? COVER_JPEG_QUALITY, transparent);
      const seed = ctx ? extractSeedFromCanvas(ctx, canvas.width, canvas.height) : FALLBACK_COVER_SEED;
      return { kind, dataUrl, seed, blob: file, transparent };
    } finally {
      URL.revokeObjectURL(url);
    }
  }
  const result = await compressImageFile(file, { maxEdge, quality: options.quality ?? COVER_JPEG_QUALITY });
  return { kind: COVER_KINDS.STATIC, dataUrl: result.dataUrl, seed: result.seed, blob: null, transparent: !!result.transparent };
}
