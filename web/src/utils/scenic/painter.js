/**
 * Canvas2D 绘制适配层
 *
 * 用 Canvas2D 复刻桌面端 `ui.Painter` 的常用调用语义：
 * 矩形/圆角矩形、线性/径向渐变、Path2D 填充与描边、多边形折线、裁剪、变换与图片绘制。
 * 所有颜色使用 `{ r, g, b, a }`（0–255），由 color.js 的 cssColor 转为 CSS 字符串。
 */

import { cssColor, withAlpha } from './color.js';

function applyStops(gradient, stops) {
  for (const stop of stops || []) {
    const at = Math.min(1, Math.max(0, Number(stop.at)));
    const color = stop.alpha === undefined ? stop.color : withAlpha(stop.color, stop.alpha);
    gradient.addColorStop(at, cssColor(color));
  }
}

export function roundRectPath(ctx, x, y, w, h, radius) {
  const r = Math.min(Math.abs(radius) || 0, Math.abs(w) / 2, Math.abs(h) / 2);
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.lineTo(x + w - r, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + r);
  ctx.lineTo(x + w, y + h - r);
  ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  ctx.lineTo(x + r, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - r);
  ctx.lineTo(x, y + r);
  ctx.quadraticCurveTo(x, y, x + r, y);
  ctx.closePath();
}

export function fillRect(ctx, x, y, w, h, radius, color) {
  if (w <= 0 || h <= 0 || !color) return;
  if (radius > 0) {
    roundRectPath(ctx, x, y, w, h, radius);
    ctx.fillStyle = cssColor(color);
    ctx.fill();
    return;
  }
  ctx.fillStyle = cssColor(color);
  ctx.fillRect(x, y, w, h);
}

export function fillCircle(ctx, cx, cy, radius, color) {
  if (radius <= 0 || !color) return;
  ctx.beginPath();
  ctx.arc(cx, cy, radius, 0, Math.PI * 2);
  ctx.fillStyle = cssColor(color);
  ctx.fill();
}

export function verticalGradient(ctx, x, y0, y1, stops) {
  const gradient = ctx.createLinearGradient(x, y0, x, y1 === y0 ? y0 + 1 : y1);
  applyStops(gradient, stops);
  return gradient;
}

export function horizontalGradient(ctx, x0, x1, y, stops) {
  const gradient = ctx.createLinearGradient(x0, y, x1 === x0 ? x0 + 1 : x1, y);
  applyStops(gradient, stops);
  return gradient;
}

export function radialGradient(ctx, cx, cy, radius, stops) {
  const gradient = ctx.createRadialGradient(cx, cy, 0, cx, cy, Math.max(radius, 0.01));
  applyStops(gradient, stops);
  return gradient;
}

export function fillPath(ctx, path, color) {
  if (!path || !color) return;
  ctx.fillStyle = cssColor(color);
  ctx.fill(path);
}

export function fillPathGradient(ctx, path, y0, y1, stops) {
  if (!path) return;
  ctx.fillStyle = verticalGradient(ctx, 0, y0, y1, stops);
  ctx.fill(path);
}

export function strokePath(ctx, path, lineWidth, color) {
  if (!path || !color) return;
  ctx.save();
  ctx.lineWidth = lineWidth;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.strokeStyle = cssColor(color);
  ctx.stroke(path);
  ctx.restore();
}

export function strokePolyline(ctx, points, lineWidth, color) {
  if (!points || points.length < 2 || !color) return;
  ctx.save();
  ctx.lineWidth = lineWidth;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.strokeStyle = cssColor(color);
  ctx.beginPath();
  ctx.moveTo(points[0][0], points[0][1]);
  for (let i = 1; i < points.length; i += 1) {
    ctx.lineTo(points[i][0], points[i][1]);
  }
  ctx.stroke();
  ctx.restore();
}

export function line(ctx, x1, y1, x2, y2, width, color) {
  if (!color) return;
  ctx.save();
  ctx.lineWidth = width;
  ctx.lineCap = 'round';
  ctx.strokeStyle = cssColor(color);
  ctx.beginPath();
  ctx.moveTo(x1, y1);
  ctx.lineTo(x2, y2);
  ctx.stroke();
  ctx.restore();
}

export function clipRect(ctx, x, y, w, h, radius, fn) {
  ctx.save();
  if (radius > 0) {
    roundRectPath(ctx, x, y, w, h, radius);
  } else {
    ctx.beginPath();
    ctx.rect(x, y, w, h);
  }
  ctx.clip();
  fn();
  ctx.restore();
}

export function clipPath(ctx, path, fn) {
  if (!path) return;
  ctx.save();
  ctx.clip(path);
  fn();
  ctx.restore();
}

export function withTranslate(ctx, dx, dy, fn) {
  ctx.save();
  ctx.translate(dx, dy);
  fn();
  ctx.restore();
}

export function withRotate(ctx, angleDeg, cx, cy, fn) {
  ctx.save();
  ctx.translate(cx, cy);
  ctx.rotate(angleDeg * Math.PI / 180);
  ctx.translate(-cx, -cy);
  fn();
  ctx.restore();
}

/** 按 contain 等比缩放绘制图片；图片未加载完成时跳过。 */
export function drawImageContain(ctx, img, x, y, w, h) {
  if (!img || !img.complete || !img.naturalWidth || !img.naturalHeight) return;
  const scale = Math.min(w / img.naturalWidth, h / img.naturalHeight);
  const dw = img.naturalWidth * scale;
  const dh = img.naturalHeight * scale;
  ctx.drawImage(img, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh);
}

export function drawFourPointSparkle(ctx, cx, cy, radius, color) {
  if (radius <= 0 || !color) return;
  const inner = radius * 0.24;
  const path = new Path2D();
  path.moveTo(cx, cy - radius);
  path.lineTo(cx + inner, cy - inner);
  path.lineTo(cx + radius, cy);
  path.lineTo(cx + inner, cy + inner);
  path.lineTo(cx, cy + radius);
  path.lineTo(cx - inner, cy + inner);
  path.lineTo(cx - radius, cy);
  path.lineTo(cx - inner, cy - inner);
  path.closePath();
  fillPath(ctx, path, color);
}

export function drawFireworkBurst(ctx, cx, cy, radius, primary, accent, alpha) {
  if (alpha <= 0.01) return;
  for (let i = 0; i < 10; i += 1) {
    const angle = i * (Math.PI * 2 / 10);
    const cos = Math.cos(angle);
    const sin = Math.sin(angle);
    const color = i % 2 === 1 ? accent : primary;
    strokePolyline(
      ctx,
      [
        [cx + cos * radius * 0.25, cy + sin * radius * 0.25],
        [cx + cos * radius, cy + sin * radius]
      ],
      1.2,
      withAlpha(color, alpha)
    );
    const ex = cx + cos * radius;
    const ey = cy + sin * radius;
    fillCircle(ctx, ex, ey, 1.3, withAlpha(color, alpha));
  }
}
