/**
 * 验证码图像预处理：把 JPEG/PNG/GIF 字节解成 80×25 灰度并归一化。
 *
 * 规则三端必须位精确一致：
 *   L = round(0.299 R + 0.587 G + 0.114 B)
 *   x = (255 - L) / 255          墨迹为高值
 *
 * 浏览器里解码 JPEG 只能走 canvas。油猴脚本跑在教务页面上，document 可用；
 * Node 测试不走这里，直接用黄金向量里预提取的灰度数组。
 */

const GRAY = [0.299, 0.587, 0.114];

/**
 * 从 RGBA 像素数据算归一化灰度向量。
 * @param {Uint8ClampedArray|Uint8Array} rgba
 * @param {number} width
 * @param {number} height
 * @returns {Float32Array}
 */
export function rgbaToInput(rgba, width, height) {
  const out = new Float32Array(width * height);
  let p = 0;
  for (let i = 0; i < out.length; i += 1, p += 4) {
    const l = Math.round(GRAY[0] * rgba[p] + GRAY[1] * rgba[p + 1] + GRAY[2] * rgba[p + 2]);
    out[i] = (255 - l) / 255;
  }
  return out;
}

/**
 * 把图像字节解成像素。优先 createImageBitmap + OffscreenCanvas（不污染 DOM），
 * 不可用时回退到 <img> + 普通 canvas。
 * @param {ArrayBuffer|Uint8Array} bytes
 * @param {{width: number, height: number}} expected 期望尺寸，不符时抛错
 * @returns {Promise<Float32Array>}
 */
export async function decodeToInput(bytes, expected) {
  if (!bytes || bytes.byteLength === 0) {
    throw new Error('验证码图片数据为空');
  }
  const buf = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let width = 0;
  let height = 0;
  let rgba = null;

  if (typeof createImageBitmap === 'function') {
    const bmp = await createImageBitmap(new Blob([buf]));
    try {
      width = bmp.width;
      height = bmp.height;
      const canvas = typeof OffscreenCanvas !== 'undefined'
        ? new OffscreenCanvas(width, height)
        : Object.assign(document.createElement('canvas'), { width, height });
      const ctx = canvas.getContext('2d', { willReadFrequently: true });
      ctx.drawImage(bmp, 0, 0);
      rgba = ctx.getImageData(0, 0, width, height).data;
    } finally {
      if (bmp.close) bmp.close();
    }
  } else {
    const url = URL.createObjectURL(new Blob([buf]));
    try {
      const img = await new Promise((resolve, reject) => {
        const el = new Image();
        el.onload = () => resolve(el);
        el.onerror = () => reject(new Error('验证码图片解码失败'));
        el.src = url;
      });
      width = img.naturalWidth;
      height = img.naturalHeight;
      const canvas = document.createElement('canvas');
      canvas.width = width;
      canvas.height = height;
      const ctx = canvas.getContext('2d', { willReadFrequently: true });
      ctx.drawImage(img, 0, 0);
      rgba = ctx.getImageData(0, 0, width, height).data;
    } finally {
      URL.revokeObjectURL(url);
    }
  }

  if (width !== expected.width || height !== expected.height) {
    throw new Error(`验证码尺寸不符：${width}×${height}，期望 ${expected.width}×${expected.height}`);
  }
  return rgbaToInput(rgba, width, height);
}
