/**
 * 寒暑假专属风景场景
 *
 * 移植 `desktop/internal/ui/dashboard_scenic.go`：
 * - 寒假：滑雪雪道、旗门、滑雪吉祥物与雪粉飞溅。
 * - 暑假：海浪、椰树、冲浪吉祥物与水花。
 */

import { hexToColor, lerpColor, withAlpha } from './color.js';
import { skyDarkness } from './astronomy.js';
import {
  drawImageContain,
  fillCircle,
  fillPath,
  fillPathGradient,
  fillRect,
  line,
  strokePath,
  withRotate
} from './painter.js';

const WHITE = hexToColor('#FFFFFF');

function addPinePath(path, x, y, height, width) {
  for (let i = 0; i <= 4; i += 1) {
    const half = width * (0.19 + i * 0.078);
    const bottom = y - height * (0.57 - 0.14 * i);
    path.moveTo(x, bottom - height * 0.43);
    path.lineTo(x - half, bottom);
    path.lineTo(x, bottom - height * 0.04);
    path.lineTo(x + half, bottom);
    path.closePath();
  }
}

/** 寒假滑雪场景。 */
export function drawWinterSkiScene(ctx, w, h, spec, colors, t, image) {
  const darkness = skyDarkness(spec.sky);
  const snowLight = lerpColor(hexToColor('#F3F8FF'), hexToColor('#9EB9DC'), darkness * 0.58);
  const snowMid = lerpColor(hexToColor('#D5E6FA'), hexToColor('#537099'), darkness * 0.62);
  const snowShadow = lerpColor(hexToColor('#8FB0D9'), colors.base, 0.48 + darkness * 0.25);

  // 1. 远景缓坡与主滑雪雪道
  const backSlope = new Path2D();
  backSlope.moveTo(w * 0.18, h);
  backSlope.quadraticCurveTo(w * 0.58, h * 0.72, w, h * 0.58);
  backSlope.lineTo(w, h);
  backSlope.closePath();
  fillPathGradient(ctx, backSlope, h * 0.58, h, [
    { color: withAlpha(snowMid, 0.92), at: 0 },
    { color: snowShadow, at: 1 }
  ]);

  const mainSlope = new Path2D();
  mainSlope.moveTo(0, h * 0.92);
  mainSlope.quadraticCurveTo(w * 0.46, h * 0.84, w, h * 0.63);
  mainSlope.lineTo(w, h);
  mainSlope.lineTo(0, h);
  mainSlope.closePath();
  fillPathGradient(ctx, mainSlope, h * 0.62, h, [
    { color: snowLight, at: 0 },
    { color: snowMid, at: 0.55 },
    { color: snowShadow, at: 1 }
  ]);

  // 2. 雪道边缘覆雪松树
  const pineDark = lerpColor(hexToColor('#284366'), colors.base, 0.35 + darkness * 0.35);
  const trees = new Path2D();
  const frost = new Path2D();
  const treeSpecs = [
    [0.93, 0.67, 0.14],
    [0.88, 0.7, 0.1],
    [0.46, 0.83, 0.09],
    [0.39, 0.86, 0.07],
    [0.12, 0.9, 0.11]
  ];
  for (const [ux, uy, uh] of treeSpecs) {
    const tx = w * ux;
    const ty = h * uy;
    const tall = h * uh;
    addPinePath(trees, tx, ty, tall, tall * 0.44);
    for (let j = 0; j <= 2; j += 1) {
      const py = ty - tall * (0.62 - 0.16 * j);
      const rad = tall * (0.06 + j * 0.03);
      frost.moveTo(tx - rad, py);
      frost.lineTo(tx, py - tall * 0.2);
      frost.lineTo(tx + rad, py);
      frost.closePath();
    }
  }
  fillPath(ctx, trees, pineDark);
  fillPath(ctx, frost, withAlpha(WHITE, 0.42 - darkness * 0.15));

  // 3. 滑雪回转旗门（红/蓝）
  const drawGate = (ux, uy, flagColor, phaseOffset) => {
    const gx = w * ux;
    const gy = h * uy;
    const poleH = 22;
    const flutter = Math.sin(t * 3.2 + phaseOffset) * 2;
    line(ctx, gx, gy, gx, gy - poleH, 1.6, withAlpha(hexToColor('#E2E8F0'), 0.9));
    const flag = new Path2D();
    flag.moveTo(gx, gy - poleH);
    flag.lineTo(gx - 11, gy - poleH + 3 + flutter * 0.5);
    flag.lineTo(gx, gy - poleH + 7.5);
    flag.closePath();
    fillPath(ctx, flag, withAlpha(flagColor, 0.88));
  };
  drawGate(0.56, 0.8, hexToColor('#EF4444'), 0);
  drawGate(0.84, 0.7, hexToColor('#3B82F6'), 1.6);

  // 4. 双道弧形滑雪板刻痕与板底接触阴影
  const trackColor = withAlpha(lerpColor(hexToColor('#6488B8'), colors.base, 0.28), 0.42);
  const track1 = new Path2D();
  track1.moveTo(w * 0.76, h - 22);
  track1.quadraticCurveTo(w * 0.86, h - 34, w * 0.99, h * 0.65);
  const track2 = new Path2D();
  track2.moveTo(w * 0.78, h - 18);
  track2.quadraticCurveTo(w * 0.88, h - 29, w * 1.01, h * 0.675);
  strokePath(ctx, track1, 2.2, trackColor);
  strokePath(ctx, track2, 1.8, trackColor);

  fillRect(ctx, w * 0.71, h - 22, w * 0.1, 5.5, 2.75, withAlpha(hexToColor('#1D3557'), 0.26));

  // 5. 滑雪吉祥物
  if (image) {
    const imgH = Math.min(84, h * 0.38);
    const imgW = imgH * 1.05;
    const bob = Math.sin(t * 2.4) * 2.4;
    const tilt = -4 + Math.sin(t * 1.8) * 1.8;
    const imgX = w * 0.75 - imgW * 0.5;
    const imgY = h - 18 - imgH + bob;
    const cx = imgX + imgW * 0.5;
    const cy = imgY + imgH * 0.65;
    withRotate(ctx, tilt, cx, cy, () => {
      drawImageContain(ctx, image, imgX, imgY, imgW, imgH);
    });
  }

  // 6. 板尾向右上扬起的动态雪粉飞溅
  const baseX = w * 0.78;
  const baseY = h - 23;
  for (let i = 0; i <= 8; i += 1) {
    const u = (t * 0.85 + i * 0.11) % 1;
    const px = baseX + u * 36 + Math.sin(i * 2.1) * 4;
    const py = baseY - u * 16 - Math.sin(u * Math.PI) * 9 + (i % 3) * 2;
    const rad = 1.6 + (1 - u) * 2.6;
    fillCircle(ctx, px, py, rad, withAlpha(WHITE, (1 - u) * 0.78));
  }
}

/** 暑假冲浪场景。 */
export function drawSummerSurfScene(ctx, w, h, spec, colors, t, image) {
  const darkness = skyDarkness(spec.sky);
  const oceanDeep = lerpColor(hexToColor('#0A4D8C'), colors.base, 0.3 + darkness * 0.45);
  const oceanMid = lerpColor(hexToColor('#1386C8'), hexToColor('#1E4C78'), darkness * 0.58);
  const oceanCrest = lerpColor(hexToColor('#4AD3E8'), hexToColor('#3E78A8'), darkness * 0.55);
  const foamColor = lerpColor(hexToColor('#F0FAFF'), hexToColor('#BAD9F0'), darkness * 0.45);

  // 1. 远景左侧热带小岛与椰树剪影
  const islandColor = lerpColor(hexToColor('#134B5F'), colors.base, 0.42 + darkness * 0.32);
  const island = new Path2D();
  island.moveTo(0, h * 0.79);
  island.quadraticCurveTo(w * 0.14, h * 0.71, w * 0.31, h * 0.79);
  island.lineTo(0, h * 0.82);
  island.closePath();
  fillPath(ctx, island, withAlpha(islandColor, 0.85));

  const drawPalm = (bx, by, trunkH, lean) => {
    const topX = bx + lean;
    const topY = by - trunkH;
    const trunk = new Path2D();
    trunk.moveTo(bx, by);
    trunk.quadraticCurveTo(bx + lean * 0.35, by - trunkH * 0.55, topX, topY);
    strokePath(ctx, trunk, 2.2, islandColor);
    for (const angle of [-2.5, -1.7, -0.9, -0.25, 0.35]) {
      const length = trunkH * 0.48;
      const tipX = topX + Math.cos(angle) * length;
      const tipY = topY + Math.sin(angle) * length * 0.65 + 3;
      const leaf = new Path2D();
      leaf.moveTo(topX, topY);
      leaf.quadraticCurveTo((topX + tipX) * 0.5, topY - 4, tipX, tipY);
      strokePath(ctx, leaf, 1.8, islandColor);
    }
  };
  drawPalm(w * 0.11, h * 0.76, 22, 5);
  drawPalm(w * 0.17, h * 0.77, 16, -4);

  // 2. 后层起伏海面
  const backWave = new Path2D();
  backWave.moveTo(0, h * 0.78);
  for (let i = 0; i <= 24; i += 1) {
    const u = i / 24;
    const wy = h * 0.785 + Math.sin(u * 10 - t * 1.4) * 3.5;
    backWave.lineTo(w * u, wy);
  }
  backWave.lineTo(w, h);
  backWave.lineTo(0, h);
  backWave.closePath();
  fillPathGradient(ctx, backWave, h * 0.76, h, [
    { color: oceanMid, at: 0 },
    { color: oceanDeep, at: 1 }
  ]);

  // 3. 右侧卷起的弧形冲浪巨浪壁
  const waveSwell = Math.sin(t * 2.1) * 2.5;
  const surfWave = new Path2D();
  surfWave.moveTo(0, h * 0.91);
  surfWave.quadraticCurveTo(w * 0.46, h * 0.85 + waveSwell * 0.6, w * 0.74, h * 0.67 + waveSwell);
  surfWave.quadraticCurveTo(w * 0.88, h * 0.585 + waveSwell, w, h * 0.64);
  surfWave.lineTo(w, h);
  surfWave.lineTo(0, h);
  surfWave.closePath();
  fillPathGradient(ctx, surfWave, h * 0.6, h, [
    { color: oceanCrest, at: 0 },
    { color: oceanMid, at: 0.5 },
    { color: oceanDeep, at: 1 }
  ]);

  // 浪壁折射高光与浪尖翻涌白色泡沫
  const waveGlow = new Path2D();
  waveGlow.moveTo(w * 0.48, h * 0.89);
  waveGlow.quadraticCurveTo(w * 0.72, h * 0.76 + waveSwell, w * 0.98, h * 0.69 + waveSwell * 0.5);
  strokePath(ctx, waveGlow, 3.5, withAlpha(hexToColor('#9DF2FF'), 0.3 - darkness * 0.12));

  const crestFoam = new Path2D();
  crestFoam.moveTo(w * 0.62, h * 0.77 + waveSwell);
  crestFoam.quadraticCurveTo(w * 0.82, h * 0.59 + waveSwell, w, h * 0.64);
  strokePath(ctx, crestFoam, 3.2, withAlpha(foamColor, 0.82));

  for (let i = 0; i <= 7; i += 1) {
    const u = i / 7;
    const fx = w * (0.66 + u * 0.33);
    const fy = h * (0.74 - Math.sin(u * Math.PI * 0.78) * 0.135) + waveSwell + Math.sin(t * 3 + i) * 1.5;
    const rad = 2.4 + (i % 3) * 1.3;
    fillCircle(ctx, fx, fy, rad, withAlpha(foamColor, 0.65));
  }

  // 冲浪板底尾流白痕
  const wake = new Path2D();
  wake.moveTo(w * 0.73, h - 20 + waveSwell * 0.6);
  wake.quadraticCurveTo(w * 0.84, h - 25 + waveSwell * 0.4, w * 0.98, h - 18);
  strokePath(ctx, wake, 3, withAlpha(foamColor, 0.68));

  // 4. 冲浪吉祥物
  if (image) {
    const imgH = Math.min(84, h * 0.38);
    const imgW = imgH * 1.05;
    const bob = Math.sin(t * 2.1) * 3.2;
    const tilt = -3 + Math.cos(t * 1.9) * 2.4;
    const imgX = w * 0.75 - imgW * 0.5;
    const imgY = h - 18 - imgH + bob;
    const cx = imgX + imgW * 0.5;
    const cy = imgY + imgH * 0.7;
    withRotate(ctx, tilt, cx, cy, () => {
      drawImageContain(ctx, image, imgX, imgY, imgW, imgH);
    });
  }

  // 5. 冲浪板尾飞溅水花与底部前景轻浪白边
  const baseX = w * 0.76;
  const baseY = h - 20 + Math.sin(t * 2.1) * 2;
  for (let i = 0; i <= 9; i += 1) {
    const u = (t * 0.92 + i * 0.1) % 1;
    const px = baseX + u * 36 + Math.sin(i * 1.9) * 4;
    const py = baseY - Math.sin(u * Math.PI) * 13 + u * 3;
    const rad = 1.5 + (1 - u) * 2.5;
    fillCircle(ctx, px, py, rad, withAlpha(WHITE, (1 - u) * 0.8));
  }
  for (let i = 0; i <= 4; i += 1) {
    const u = (t * 0.25 + i * 0.2) % 1;
    const lx = w * (0.42 + u * 0.52);
    const ly = h - (10 + (i % 3) * 5);
    fillRect(ctx, lx, ly, 18, 2, 1, withAlpha(WHITE, 0.28 * Math.sin(u * Math.PI)));
  }
}
