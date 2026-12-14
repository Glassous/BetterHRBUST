/**
 * 节日全景氛围特效
 *
 * 移植 `desktop/internal/ui/dashboard_scenic.go` 的 `drawFestivalPanoramaDesktop`，
 * 覆盖全部 13 个节日，并在右下角绘制节日 WebP 插画。
 */

import { hexToColor, withAlpha } from './color.js';
import { skyDarkness } from './astronomy.js';
import {
  drawFireworkBurst,
  drawFourPointSparkle,
  drawImageContain,
  fillCircle,
  fillRect,
  line,
  strokePolyline,
  withRotate
} from './painter.js';

/**
 * @param {CanvasRenderingContext2D} ctx
 * @param {number} w
 * @param {number} h
 * @param {object} spec
 * @param {number} t
 * @param {HTMLImageElement|null} image
 */
export function drawFestivalPanorama(ctx, w, h, spec, t, image) {
  const ground = h - 18;
  const darkness = skyDarkness(spec.sky);
  let glow = 0.34 + 0.66 * darkness;
  if (spec.isDark) glow *= 0.78;
  const phase = t * 1.5;
  const gold = withAlpha(hexToColor('#FFD588'), glow);

  // 地面承托雪坡/暗坡
  const floorColor = spec.snowEnabled ? hexToColor('#DBEBFF') : hexToColor('#243449');
  fillRect(ctx, w * 0.56, ground - 3, w * 0.46, 15, 7.5, withAlpha(floorColor, 0.62));

  switch (spec.festivalId) {
    case 'new_year':
    case 'chuxi':
    case 'spring_festival': {
      // 上升金色火花
      if (spec.festivalId !== 'chuxi') {
        for (let i = 0; i < 20; i += 1) {
          const u = (t * 0.09 + i * 0.187) % 1;
          const px = ((i * 0.278) % 1) * w + 8 * Math.sin(i + t);
          const py = (h - 18) * u;
          const rad = 1.2 + 0.5 * Math.sin(phase + i);
          fillCircle(ctx, px, py, rad, withAlpha(gold, 0.7 * u));
        }
      }
      // 周期绽放的礼花烟火
      for (let i = 0; i <= 2; i += 1) {
        const f = (t + i * 0.57) % 11;
        if (f < 1.85) {
          const fx = w * (0.52 + i * 0.16);
          const fy = h * (0.36 + 0.08 * Math.sin(i * 4));
          drawFireworkBurst(
            ctx,
            fx,
            fy,
            8 + f * 15,
            gold,
            hexToColor('#FF9987'),
            (1 - f / 1.85) * glow
          );
        }
      }
      // 摇曳红灯笼
      if (spec.festivalId !== 'new_year') {
        const lx = 0.9 * w + Math.sin(t) * 3;
        const ly = h * 0.56;
        line(ctx, lx, ly - 18, lx, ly - 9, 1, gold);
        fillRect(ctx, lx - 8, ly - 9, 16, 20, 8, withAlpha(hexToColor('#DC2626'), 0.92));
        fillRect(ctx, lx - 4, ly - 5, 8, 12, 4, withAlpha(hexToColor('#FDE68A'), 0.45 * glow));
        fillRect(ctx, lx - 5, ly - 10, 10, 2.5, 1, gold);
        fillRect(ctx, lx - 5, ly + 10, 10, 2.5, 1, gold);
        line(ctx, lx, ly + 12, lx, ly + 19, 1.2, gold);
      }
      break;
    }

    case 'yi_peng':
    case 'lantern_festival': {
      for (let i = 0; i < 6; i += 1) {
        const u = (t * 0.05 + i / 6) % 1;
        const rad = 5 + 3 * Math.sin(u * Math.PI);
        if (spec.festivalId === 'yi_peng') {
          const lx = w * (0.48 + i * 0.085);
          const ly = ground - u * (h * 0.95);
          fillCircle(ctx, lx, ly, rad * 1.2, withAlpha(hexToColor('#FBBF24'), 0.24 * glow));
          fillRect(ctx, lx - rad * 0.6, ly - rad * 0.8, rad * 1.2, rad * 1.5, rad * 0.4, withAlpha(hexToColor('#FDE68A'), 0.88));
        } else {
          const lx = w * (0.45 + u * 0.52);
          const ly = ground - 2 + Math.sin(phase + i) * 2.5;
          fillRect(ctx, lx, ly, rad * 1.5, rad * 0.55, rad * 0.28, withAlpha(gold, 0.78));
        }
      }
      break;
    }

    case 'christmas':
    case 'christmas_eve': {
      for (let i = 0; i < 9; i += 1) {
        const sx = w * (0.46 + i * 0.055);
        const sy = h * (0.52 + 0.09 * Math.sin(i * 5));
        const sr = 2.4 + 1.5 * Math.sin(phase + i);
        drawFourPointSparkle(ctx, sx, sy, sr, gold);
      }
      if (spec.festivalId === 'christmas') {
        // 右侧摇曳金铃
        const px = w * 0.91;
        const py = h * 0.5;
        withRotate(ctx, 10 * Math.sin(phase), px, py, () => {
          line(ctx, px, py, px, py + 7, 0.9, gold);
          fillCircle(ctx, px, py + 11, 6, gold);
          fillRect(ctx, px - 1.8, py + 15, 3.6, 3.6, 1.8, gold);
        });
      }
      break;
    }

    case 'mid_autumn': {
      for (let i = 0; i < 14; i += 1) {
        const px = w * (0.54 + 0.03 * i) + Math.sin(t + i) * 8;
        const py = ((i * 0.24 + t * 0.08) % 1) * (h - 18);
        fillCircle(ctx, px, py, 1.5, withAlpha(gold, 0.84));
      }
      break;
    }

    case 'setsubun': {
      for (let i = 0; i < 7; i += 1) {
        const px = w * (0.44 + i * 0.035);
        const py = ground - Math.abs(Math.sin(phase * 1.7 + i)) * (7 + i);
        fillCircle(ctx, px, py, 1.8, gold);
      }
      break;
    }

    case 'thanksgiving': {
      for (let i = 0; i < 6; i += 1) {
        const bx = w * (0.84 + i * 0.025);
        const sway = Math.sin(t * 1.4 + i * 0.4) * 3;
        const sh = 18 + i * 2;
        strokePolyline(ctx, [[bx, ground], [bx + sway, ground - sh]], 1.4, withAlpha(hexToColor('#F59E0B'), 0.85));
        fillRect(ctx, bx + sway - 2.5, ground - sh - 4, 5, 7, 2.5, withAlpha(hexToColor('#FDE68A'), 0.9));
      }
      break;
    }

    case 'easter': {
      for (let i = 0; i < 2; i += 1) {
        const bx = w * (0.82 + i * 0.06) + Math.sin(t + i) * 10;
        const by = h * 0.62 + Math.sin(phase + i) * 8;
        const wing = 4 + 3 * Math.sin(t * 4 + i);
        fillCircle(ctx, bx - wing * 0.5, by, wing * 0.5, gold);
        fillCircle(ctx, bx + wing * 0.5, by, wing * 0.5, gold);
      }
      break;
    }

    case 'halloween': {
      for (let i = 0; i < 3; i += 1) {
        const u = (t * 0.078 + i * 0.18) % 1;
        const bx = w * (1.05 - u * 0.75);
        const by = h * (0.46 + 0.09 * Math.sin(t + i));
        const span = 7 + 2 * Math.sin(phase * 3 + i);
        strokePolyline(
          ctx,
          [
            [bx - span, by - 2],
            [bx - span * 0.4, by + 1.5],
            [bx, by - 1],
            [bx + span * 0.4, by + 1.5],
            [bx + span, by - 2]
          ],
          1.8,
          hexToColor('#20162E')
        );
      }
      break;
    }

    case 'dragon_boat': {
      for (let i = 0; i < 8; i += 1) {
        const u = (t * 0.32 + i * 0.125) % 1;
        const px = w * (0.66 - 0.24 * u);
        const opacity = 0.45 * Math.sin(u * Math.PI);
        fillRect(ctx, px, ground - 3, 12 * u, 1.4, 0.7, withAlpha(hexToColor('#FFFFFF'), opacity));
      }
      break;
    }

    default:
      break;
  }

  // 右下节日专属高清 WebP 彩蛋插画
  if (image) {
    const imgH = Math.min(76, h * 0.36);
    const imgW = imgH * 1.15;
    const imgX = w * 0.76 - imgW * 0.5;
    const imgY = ground - imgH + 4;
    drawImageContain(ctx, image, imgX, imgY, imgW, imgH);
  }
}
