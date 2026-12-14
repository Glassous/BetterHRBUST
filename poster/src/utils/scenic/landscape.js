/**
 * 概览风景画核心渲染器
 *
 * 1:1 移植 `desktop/internal/ui/dashboard_scenic.go`：
 * 几何缓存、日月投影、天空/星空/云层、四层远山、湖面反光、前景树岸与校园、
 * 节日/寒暑假场景委托、季节粒子、暗角与底部渐隐。
 */

import { clamp, fade, hexToColor, lerpColor, WHITE, withAlpha } from './color.js';
import {
  clipPath,
  clipRect,
  drawFourPointSparkle,
  fillCircle,
  fillPath,
  fillPathGradient,
  fillRect,
  horizontalGradient,
  line,
  radialGradient,
  strokePath,
  strokePolyline,
  verticalGradient,
  withRotate,
  withTranslate
} from './painter.js';
import { skyDarkness, skyMoonlight, skyStars } from './astronomy.js';
import { SEASON } from './sceneSpec.js';
import { drawFestivalPanorama } from './festivalScenes.js';
import { drawWinterSkiScene, drawSummerSurfScene } from './vacationScenes.js';

const SCENIC_WHITE = withAlpha(WHITE, 1);
const ORB_MOON_COOL = hexToColor('#BED5FF');
const ORB_MOON_WARM = hexToColor('#FFDBAA');
const ORB_SUN_COOL = hexToColor('#FFF0BC');
const ORB_SUN_WARM = hexToColor('#FF9458');

let geometryEntry = null;

function mulberry32(seed) {
  let a = seed >>> 0;
  return function random() {
    a = (a + 0x6D2B79F5) >>> 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function geometryKey(spec, w, h) {
  return `${spec.dailySeed}|${spec.season}|${spec.snowEnabled ? 1 : 0}|${Math.round(w)}|${Math.round(h)}`;
}

function getScenicGeometry(spec, w, h) {
  const key = geometryKey(spec, w, h);
  if (geometryEntry && geometryEntry.key === key) return geometryEntry;
  geometryEntry = buildScenicGeometry(key, w, h, {
    seed: spec.dailySeed,
    snow: spec.snowEnabled,
    winter: spec.season === SEASON.WINTER
  });
  return geometryEntry;
}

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

function addRectPath(path, x, y, w, h) {
  path.moveTo(x, y);
  path.lineTo(x + w, y);
  path.lineTo(x + w, y + h);
  path.lineTo(x, y + h);
  path.closePath();
}

function buildScenicGeometry(key, w, h, { seed, snow, winter }) {
  const geometry = { key };

  // 180 个确定性星点/云朵/波纹种子
  const dotRng = mulberry32(seed);
  geometry.dots = Array.from({ length: 180 }, () => ({
    x: dotRng(),
    y: dotRng(),
    a: dotRng(),
    b: dotRng()
  }));

  // 季节粒子种子
  const pRng = mulberry32(seed + 31);
  const particleCount = snow ? 81 : 13 + Math.floor(pRng() * 9);
  geometry.particles = Array.from({ length: particleCount }, (_, index) => {
    const rv = pRng();
    const vv = pRng();
    let radius;
    let speed;
    if (!snow) {
      radius = 2 + rv * 2;
      speed = 9 + vv * 12;
    } else if (index < 45) {
      radius = 0.5 + rv * 0.5;
      speed = 6 + vv * 8;
    } else if (index < 71) {
      radius = 1 + rv;
      speed = 15 + vv * 13;
    } else {
      radius = 2 + rv * 1.5;
      speed = 28 + vv * 18;
    }
    return {
      x: pRng(),
      y: pRng(),
      radius,
      speed,
      phase: pRng() * 6.283185
    };
  });

  // 4 层远山山脊、松林与冬季积雪
  geometry.layers = [];
  for (let layerIndex = 0; layerIndex < 4; layerIndex += 1) {
    const rng = mulberry32(seed + 71 * layerIndex);
    const ridge = new Path2D();
    const crest = new Path2D();
    const ice = new Path2D();
    const trees = new Path2D();
    const phase = rng() * 6;
    const count = Math.max(Math.floor(w / 3), 64);
    let jitter = 0;
    let lastY = 0;
    let ridgeMinY = h;
    let ridgeMaxY = h;
    let treeMinY = h;
    let treeMaxY = 0;

    ridge.moveTo(0, h);
    for (let i = 0; i <= count; i += 1) {
      const u = i / count;
      jitter = jitter * 0.82 + (rng() - 0.5) * 0.021;
      const edge = Math.abs(u - 0.57) * 1.8;
      const y = h * (
        0.676 + 0.046 * layerIndex - edge * 0.153 +
        0.031 * Math.sin(u * 16 + phase) +
        0.014 * Math.sin(u * 50 + phase) + jitter
      );
      const x = w * u;
      ridge.lineTo(x, y);
      if (i === 0) crest.moveTo(x, y);
      else crest.lineTo(x, y);
      if (y < ridgeMinY) ridgeMinY = y;
      if (y > ridgeMaxY) ridgeMaxY = y;
      if (layerIndex < 2 && snow && i > 0) {
        const spread = 1.4 + 1.2 * Math.sin(44 * u + phase) + rng() * 2;
        const prevX = x - w / count;
        ice.moveTo(prevX, lastY);
        ice.lineTo(x, y);
        ice.lineTo(x, y + spread);
        ice.lineTo(prevX, lastY + spread * 0.7);
        ice.closePath();
      }
      lastY = y;
      if (layerIndex >= 2 && i % 2 === 0) {
        const tall = (0.012 + rng() * 0.066) * h * (0.33 + edge);
        addPinePath(trees, x, y + 2, tall, tall * 0.38);
        treeMinY = Math.min(treeMinY, y + 2 - tall);
        treeMaxY = Math.max(treeMaxY, y + 2);
      }
    }
    ridge.lineTo(w, h);
    ridge.lineTo(0, h);
    ridge.closePath();
    geometry.layers.push({ ridge, crest, ice, trees, ridgeMinY, ridgeMaxY, treeMinY, treeMaxY });
  }

  // 前景双侧树岸与校园教学楼/钟楼剪影
  const shoreRng = mulberry32(seed);
  const shore = new Path2D();
  const pine = new Path2D();
  const frost = new Path2D();
  const crowns = [new Path2D(), new Path2D(), new Path2D()];

  for (let side = 0; side <= 1; side += 1) {
    const start = side === 0 ? 0 : w;
    const sign = side === 0 ? 1 : -1;
    const span = side === 0 ? w * 0.44 : w * 0.22;
    shore.moveTo(start, h * 0.69);
    shore.bezierCurveTo(
      start + sign * span * 0.24, h * 0.71,
      start + sign * span * 0.36, h * 0.84,
      start + sign * span, h * 0.86
    );
    shore.lineTo(start, h * 0.99);
    shore.closePath();

    for (let i = 0; i <= 30; i += 1) {
      const u = shoreRng() * 0.88;
      const x = start + sign * u * span;
      const y = h * (0.744 + u * 0.135);
      const tall = h * (0.08 + shoreRng() * 0.2) * (1 - u);
      if (winter || i % 3 === 0) {
        addPinePath(pine, x, y, tall, tall * 0.42);
        if (snow) {
          for (let j = 0; j <= 3; j += 1) {
            const py = y - tall * (0.66 - 0.14 * j);
            const rad = tall * (0.05 + j * 0.028);
            frost.moveTo(x - rad, py);
            frost.lineTo(x, py - tall * 0.21);
            frost.lineTo(x + rad, py);
            frost.lineTo(x, py - tall * 0.09);
            frost.closePath();
          }
        }
      } else {
        const crown = crowns[i % 3];
        for (let k = 0; k < 6; k += 1) {
          const cx = x + (shoreRng() - 0.5) * tall * 0.42;
          const cy = y - shoreRng() * tall * 0.7;
          crown.moveTo(cx + tall * 0.21, cy);
          crown.arc(cx, cy, tall * 0.21, 0, Math.PI * 2);
        }
      }
    }
  }

  // 校园教学楼群与钟楼
  geometry.floorY = h * 0.781;
  geometry.unit = Math.min(w / 100, h / 56);
  const campusStartX = w * 0.34;
  const campus = new Path2D();
  const windows = [new Path2D(), new Path2D(), new Path2D()];
  for (let i = 0; i <= 8; i += 1) {
    const x = campusStartX + i * 3.6 * geometry.unit;
    let tall = 2 + Math.floor(shoreRng() * 4);
    if (i === 4) tall = 9;
    addRectPath(campus, x, geometry.floorY - tall * geometry.unit, 3.7 * geometry.unit, tall * geometry.unit);
    for (let j = 1; j < tall; j += 1) {
      for (let k = 0; k <= 2; k += 1) {
        const lx = x + (0.4 + k) * geometry.unit;
        const top = geometry.floorY - j * geometry.unit;
        addRectPath(windows[Math.floor(shoreRng() * 3)], lx, top, geometry.unit * 0.42, geometry.unit * 0.53);
      }
    }
  }
  geometry.towerX = campusStartX + 16.2 * geometry.unit;
  campus.moveTo(geometry.towerX - 2.4 * geometry.unit, geometry.floorY - 9 * geometry.unit);
  campus.lineTo(geometry.towerX, geometry.floorY - 12 * geometry.unit);
  campus.lineTo(geometry.towerX + 2.4 * geometry.unit, geometry.floorY - 9 * geometry.unit);
  campus.closePath();

  geometry.shore = shore;
  geometry.pine = pine;
  geometry.frost = frost;
  geometry.crowns = crowns;
  geometry.campus = campus;
  geometry.windows = windows;
  return geometry;
}

function illumination(orb, u, v) {
  const dx = (orb.x - u) / 0.31;
  const dy = (orb.y - v) / 0.45;
  const d = 1 - dx * dx - dy * dy;
  return d < 0 ? 0 : orb.glow * d;
}

function projectOrb(spec, body, lunar, aspect) {
  const sky = spec.sky;
  const high = clamp(body.altitude / 70, 0, 1);
  const x = lunar
    ? clamp(0.69 + (body.azimuth - 180) * 0.00185, 0.48, 0.86)
    : sky.solarX;
  let radius;
  if (lunar && spec.festivalId === 'mid_autumn') radius = 0.146;
  else if (lunar) radius = 0.062 + 0.05 * skyDarkness(sky);
  else radius = 0.112;

  const maxRad = 0.127 * aspect;
  if (maxRad > 0 && radius > maxRad) radius = maxRad;
  if (radius > 0.16) radius = 0.16;

  const horizon = 0.727 - Math.abs(x - 0.57) * 0.24;
  const zenith = Math.min(0.44, Math.max(0.2, 0.22 + radius * 0.6));
  const y = horizon - (horizon - zenith) * Math.pow(high, 0.62);
  const warm = fade(body.altitude, 0, 18);
  const visibility = lunar
    ? 1 - fade(body.altitude, 0, 1.5)
    : 1 - fade(body.altitude, -0.833, 0.8);
  const color = lunar
    ? lerpColor(ORB_MOON_COOL, ORB_MOON_WARM, warm)
    : lerpColor(ORB_SUN_COOL, ORB_SUN_WARM, warm);
  let opacity = visibility;
  if (lunar) {
    opacity = visibility * (0.35 + 0.65 * skyDarkness(sky)) * (1 - fade(sky.fraction, 0.005, 0.065));
  }
  let glow = 1 - fade(body.altitude, -6, 0);
  if (lunar) glow = skyMoonlight(sky);
  return { x, y, radius, opacity, glow, color };
}

function computeCelestialLayout(spec, aspect) {
  const sun = projectOrb(spec, spec.sky.sun, false, aspect);
  const moon = projectOrb(spec, spec.sky.moon, true, aspect);
  const layout = {
    sun,
    moon,
    dominant() {
      return this.sun.glow >= this.moon.glow ? this.sun : this.moon;
    }
  };
  if (sun.opacity <= 0 || moon.opacity <= 0 || aspect <= 0) return layout;

  // 日月同时可见时在水平方向错开，防止宽屏压缩投影产生假食
  const gap = sun.radius + moon.radius + 0.018;
  const dy = moon.y - sun.y;
  const dx = Math.sqrt(Math.max(0, gap * gap - dy * dy)) / aspect;
  const side = spec.sky.moon.azimuth - spec.sky.sun.azimuth;
  const separated = side < 0 ? Math.min(moon.x, sun.x - dx) : Math.max(moon.x, sun.x + dx);
  const x = clamp(moon.x + (separated - moon.x) * sun.opacity, 0.46, 0.88);
  const dist = Math.hypot((x - sun.x) * aspect, dy);
  const vis = 1 - sun.opacity * fade(dist, sun.radius, gap);
  moon.x = x;
  moon.opacity *= vis;
  moon.glow *= vis;
  return layout;
}

function buildMoonPhasePath(cx, cy, radius, fraction) {
  const path = new Path2D();
  for (let step = 0; step <= 48; step += 1) {
    const theta = Math.PI * (step / 48 - 0.5);
    const x = cx + radius * Math.cos(theta);
    const y = cy + radius * Math.sin(theta);
    if (step === 0) path.moveTo(x, y);
    else path.lineTo(x, y);
  }
  const scale = 1 - 2 * fraction;
  for (let step = 48; step >= 0; step -= 1) {
    const theta = Math.PI * (step / 48 - 0.5);
    path.lineTo(cx + radius * Math.cos(theta) * scale, cy + radius * Math.sin(theta));
  }
  path.closePath();
  return path;
}

function drawSkyAtmosphere(ctx, w, h, geometry, spec, colors, layout, source, t) {
  const stars = colors.stars;

  // 闪烁星点与四角星芒
  if (stars > 0.01) {
    for (let i = 0; i < 84; i += 1) {
      const dot = geometry.dots[i];
      const px = dot.x * w;
      const py = dot.y * h * 0.68;
      const suppression = illumination(layout.moon, dot.x, dot.y * 0.68);
      const a = (1 - 0.94 * suppression) * stars * (0.58 + 0.34 * Math.sin(t * (1 + dot.b) + 32 * dot.a));
      if (a <= 0.01) continue;
      if (i % 12 === 0) {
        drawFourPointSparkle(ctx, px, py, 2 + dot.a * 2, withAlpha(SCENIC_WHITE, a));
      } else {
        fillCircle(ctx, px, py, 0.35 + dot.a * 0.65, withAlpha(SCENIC_WHITE, a));
      }
    }

    // 银河微尘
    const moonFactor = 1 - skyMoonlight(spec.sky);
    if (moonFactor > 0.02) {
      for (const dot of geometry.dots) {
        const px = w * dot.x;
        const py = (0.62 - 0.48 * dot.x + 0.14 * dot.y) * h;
        const a = stars * (0.15 + 0.3 * dot.a) * moonFactor;
        fillCircle(ctx, px, py, 0.3 + 0.42 * dot.b, withAlpha(SCENIC_WHITE, a));
      }
    }
  }

  // 受光飘云
  for (let i = 0; i <= 6; i += 1) {
    const dot = geometry.dots[90 + i];
    const u = ((dot.x + t * (0.004 + dot.a * 0.005)) % 1.4) - 0.2;
    const cx = u * w;
    const cy = h * (0.24 + dot.y * 0.36);
    const light = illumination(source, u, 0.24 + dot.y * 0.36);
    const color = withAlpha(
      lerpColor(SCENIC_WHITE, source.color, light),
      0.025 + (1 - stars) * 0.04 + light * 0.055
    );
    for (let k = 0; k <= 5; k += 1) {
      const rd = geometry.dots[100 + k + i];
      const ox = cx + (rd.x - 0.5) * w * 0.14;
      const oy = cy - rd.y * 8;
      const ow = w * (0.06 + rd.b * 0.16);
      const oh = 2.5 + rd.a * 9;
      fillRect(ctx, ox, oy, ow, oh, oh * 0.5, color);
    }
  }

  // 夜间偶发流星 / 白昼远方飞鸟
  const pass = (t + geometry.dots[0].a * 10) % 16;
  if (stars > 0.5 && pass < 1.2) {
    const sx = w * (0.95 - pass * 0.38);
    const sy = h * (0.13 + pass * 0.32);
    const ex = sx + 0.12 * w;
    const ey = sy - 0.11 * h;
    const alpha = Math.sin((pass / 1.2) * Math.PI);
    if (alpha > 0) {
      strokePolyline(ctx, [[sx, sy], [ex, ey]], 1.1, withAlpha(SCENIC_WHITE, alpha * 0.85));
    }
  } else if (stars < 0.5 && pass < 11) {
    for (let i = 0; i <= 2; i += 1) {
      const bx = w * (pass / 9 - 0.12 + i * 0.045);
      const by = h * (0.3 + i * 0.035);
      const wingY = -2 + Math.sin(4 * t + i);
      const color = withAlpha(colors.base, 0.55);
      strokePolyline(ctx, [[bx - 4, by + wingY], [bx, by], [bx + 4, by + wingY]], 1, color);
    }
  }
}

function drawCelestialBodies(ctx, w, h, spec, layout, t) {
  const pulse = 0.975 + 0.025 * Math.sin(t * 0.49);
  for (const lunar of [true, false]) {
    const orb = lunar ? layout.moon : layout.sun;
    if (orb.radius <= 0 || (orb.glow <= 0 && orb.opacity <= 0)) continue;
    const cx = orb.x * w;
    const cy = orb.y * h;
    const radius = orb.radius * h;
    if (radius <= 0.5) continue;

    const phase = spec.sky.fraction;
    const angle = spec.sky.limbAngle;
    const rad = (angle * Math.PI) / 180;
    let gx = cx;
    let gy = cy;
    if (lunar) {
      gx += Math.cos(rad) * radius * 0.68 * (1 - phase);
      gy += Math.sin(rad) * radius * 0.68 * (1 - phase);
    }

    const glowRange = lunar
      ? 4.5 * (0.55 + phase * 0.45)
      : 5.5 + fade(spec.sky.sun.altitude, 0, 12);
    const extent = radius * glowRange;
    let power = 1;
    let alpha = orb.opacity;
    if (spec.isDark) {
      power = 0.68;
      alpha *= 0.84;
    }

    const glowAlpha = clamp(orb.glow * pulse * power, 0, 1);
    if (glowAlpha > 0.005) {
      const stops = lunar
        ? [
            { color: withAlpha(orb.color, glowAlpha), at: 0 },
            { color: withAlpha(hexToColor('#E0ECFF'), 0.67 * glowAlpha), at: 1.08 / 4.5 },
            { color: withAlpha(hexToColor('#C1D8FF'), 0.38 * glowAlpha), at: 1.6 / 4.5 },
            { color: withAlpha(hexToColor('#91B1ED'), 0.15 * glowAlpha), at: 2.8 / 4.5 },
            { color: withAlpha(hexToColor('#788BD2'), 0), at: 1 }
          ]
        : [
            { color: withAlpha(SCENIC_WHITE, glowAlpha), at: 0 },
            { color: withAlpha(orb.color, 0.86 * glowAlpha), at: Math.min(0.95, 1.15 / glowRange) },
            { color: withAlpha(orb.color, 0.46 * glowAlpha), at: Math.min(0.97, 1.8 / glowRange) },
            { color: withAlpha(orb.color, 0.18 * glowAlpha), at: Math.min(0.99, 3.2 / glowRange) },
            { color: withAlpha(orb.color, 0), at: 1 }
          ];
      ctx.fillStyle = radialGradient(ctx, gx, gy, extent, stops);
      ctx.fillRect(gx - extent, gy - extent, extent * 2, extent * 2);
    }

    if (alpha > 0.01) {
      const core = lunar ? hexToColor('#F3F7FF') : hexToColor('#FFFEF1');
      const discStops = [
        { color: withAlpha(core, alpha), at: 0 },
        { color: withAlpha(orb.color, alpha), at: 1 }
      ];
      if (!lunar) {
        ctx.fillStyle = verticalGradient(ctx, 0, cy - radius, cy + radius, discStops);
        ctx.beginPath();
        ctx.arc(cx, cy, radius, 0, Math.PI * 2);
        ctx.fill();
      } else {
        const mask = buildMoonPhasePath(cx, cy, radius, phase);
        withRotate(ctx, angle, cx, cy, () => {
          clipPath(ctx, mask, () => {
            ctx.fillStyle = verticalGradient(ctx, 0, cy - radius, cy + radius, discStops);
            ctx.beginPath();
            ctx.arc(cx, cy, radius, 0, Math.PI * 2);
            ctx.fill();
            // 月海环形山暗斑
            for (let i = 1; i <= 14; i += 1) {
              const sx = cx + Math.sin(i * 3.4) * radius * 0.62;
              const sy = cy + Math.cos(i * 5.4) * radius * 0.62;
              const sr = radius * (0.055 + 0.038 * (i % 5));
              fillCircle(ctx, sx, sy, sr, withAlpha(hexToColor('#6078A2'), 0.073 * alpha));
            }
          });
        });
      }

      // 掠过天体的轻薄云丝
      for (let i = 0; i <= 2; i += 1) {
        const u = (t * 0.015 + i * 0.37) % 1;
        const opacity = Math.sin(u * Math.PI) * 0.15 * alpha;
        if (opacity > 0.005) {
          const ox = cx + (u * 6 - 4.5) * radius;
          const oy = cy + (i - 1) * radius * 0.42;
          const ow = radius * 3;
          const oh = Math.max(1, radius * 0.12);
          fillRect(ctx, ox, oy, ow, oh, oh * 0.5, withAlpha(orb.color, opacity));
        }
      }
    }
  }
}

function drawCozySnowyCabin(ctx, cx, baseY, w, h, t) {
  const bodyW = w * 0.82;
  const wallH = h * 0.5;
  const leftX = cx - bodyW * 0.5;
  const wallTopY = baseY - wallH;
  const peakY = baseY - h;

  // 烟囱
  const chimW = Math.max(5, w * 0.14);
  const chimX = cx + bodyW * 0.16;
  fillRect(ctx, chimX, peakY - 4, chimW, wallTopY - peakY + 4, 1, hexToColor('#8E352B'));
  fillRect(ctx, chimX - 0.6, peakY - 5.5, chimW + 1.2, 2.2, 1, withAlpha(SCENIC_WHITE, 0.94));

  // 木屋主体
  const body = new Path2D();
  body.moveTo(leftX, baseY);
  body.lineTo(leftX, wallTopY);
  body.lineTo(cx, peakY + 2);
  body.lineTo(leftX + bodyW, wallTopY);
  body.lineTo(leftX + bodyW, baseY);
  body.closePath();
  fillPath(ctx, body, hexToColor('#8B5230'));

  // 暖光窗格
  const winSize = Math.max(7, bodyW * 0.26);
  const winX = cx + bodyW * 0.08;
  const winY = wallTopY + wallH * 0.24;
  const pulse = 0.85 + 0.15 * (Math.sin(t * 1.4) * 0.5 + 0.5);
  const glowR = winSize * 0.9;
  fillCircle(ctx, winX + winSize * 0.5, winY + winSize * 0.5, glowR, withAlpha(hexToColor('#FBBF24'), 0.26 * pulse));
  fillRect(ctx, winX, winY, winSize, winSize, 1.5, hexToColor('#FDE68A'));
  line(ctx, winX + winSize * 0.5, winY, winX + winSize * 0.5, winY + winSize, 0.9, hexToColor('#4A2814'));
  line(ctx, winX, winY + winSize * 0.5, winX + winSize, winY + winSize * 0.5, 0.9, hexToColor('#4A2814'));

  // 屋门
  const doorW = Math.max(6, bodyW * 0.24);
  const doorH = wallH * 0.66;
  fillRect(ctx, leftX + bodyW * 0.14, baseY - doorH, doorW, doorH, 2, hexToColor('#4A2511'));

  // 厚雪人字屋顶
  const overhang = (w - bodyW) * 0.65;
  const roof = new Path2D();
  roof.moveTo(leftX - overhang, wallTopY + 2);
  roof.lineTo(cx, peakY - 2);
  roof.lineTo(leftX + bodyW + overhang, wallTopY + 2);
  roof.lineTo(leftX + bodyW + overhang * 0.6, wallTopY + 5);
  roof.lineTo(cx, peakY + 3);
  roof.lineTo(leftX - overhang * 0.6, wallTopY + 5);
  roof.closePath();
  fillPath(ctx, roof, hexToColor('#E8F1FF'));
}

function drawScenicShore(ctx, w, h, geometry, spec, colors, source, t) {
  const dark = lerpColor(colors.base, colors.leaves, 0.26);
  let crownColors;
  if (spec.season === SEASON.SPRING) {
    crownColors = [hexToColor('#FFB4C9'), hexToColor('#E791AF'), colors.leaves];
  } else if (spec.season === SEASON.AUTUMN) {
    crownColors = [hexToColor('#FFB84E'), hexToColor('#C34E33'), colors.leaves];
  } else {
    crownColors = [colors.leaves, dark, lerpColor(colors.leaves, colors.horizon, 0.24)];
  }

  // 非节日时绘制校园教学楼群与钟楼
  if (!spec.festivalId) {
    fillPath(ctx, geometry.campus, lerpColor(colors.middle, colors.base, 0.44));
    for (let i = 0; i < 3; i += 1) {
      const alpha = 0.25 + 0.42 * colors.stars + 0.14 * Math.sin(t * 0.45 + i * 3);
      fillPath(ctx, geometry.windows[i], withAlpha(hexToColor('#FFD598'), clamp(alpha, 0.1, 0.95)));
    }
    const clockR = geometry.unit;
    fillCircle(
      ctx,
      geometry.towerX,
      geometry.floorY - 7.5 * geometry.unit,
      clockR,
      hexToColor('#FFE3B2')
    );
  }

  // 左右前景树岸与随风轻摆的树冠
  fillPath(ctx, geometry.shore, dark);
  for (let i = 0; i < 3; i += 1) {
    const sway = Math.sin(t + i) * 0.8;
    const color = lerpColor(crownColors[i], colors.base, 0.18 + 0.44 * colors.stars);
    withTranslate(ctx, sway, 0, () => {
      fillPath(ctx, geometry.crowns[i], color);
    });
  }
  fillPath(ctx, geometry.pine, dark);
  if (spec.snowEnabled) {
    fillPath(ctx, geometry.frost, withAlpha(hexToColor('#D8E8FF'), 0.37 + source.glow * 0.22));
  }

  // 冬季降雪非节日时右下角绘制温馨雪屋与袅袅炊烟
  if (spec.season === SEASON.WINTER && !spec.festivalId && spec.snowEnabled) {
    const cx = w * 0.89;
    const cy = h * 0.844;
    const cw = Math.min(48, w * 0.12);
    fillRect(ctx, cx - cw * 0.72, cy - 2, cw * 1.9, 10, 5, dark);
    fillRect(ctx, cx - cw * 0.63, cy - 2, cw * 1.35, 4, 2, hexToColor('#C9D9F1'));
    drawCozySnowyCabin(ctx, cx, cy, cw, cw * 0.73, t);
    for (let i = 0; i <= 8; i += 1) {
      const u = (t * 0.21 + i / 9) % 1;
      const pr = cw * (0.05 + 0.1 * u);
      const px = cx + cw * (0.24 + 0.1 * Math.sin(t + u * 4));
      const py = cy - cw * (0.58 + u * 0.8);
      fillCircle(ctx, px, py, pr, withAlpha(SCENIC_WHITE, 0.24 * (1 - u)));
    }
  }
}

function drawSeasonalParticles(ctx, w, h, geometry, spec, layout, t) {
  if (spec.season === SEASON.WINTER && !spec.snowEnabled) return;
  const snow = spec.snowEnabled;
  const fireflies = spec.season === SEASON.SUMMER && skyStars(spec.sky) > 0.6;
  const wind = Math.sin(spec.dailySeed) * 7;
  const dominant = layout.dominant();

  for (let index = 0; index < geometry.particles.length; index += 1) {
    const point = geometry.particles[index];
    const wave = Math.sin(point.phase + t * (0.54 + point.x));
    let rx = (w * point.x + t * wind + wave * 14) % w;
    if (rx < 0) rx += w;
    const ry = fireflies
      ? h * (0.49 + 0.37 * point.y + 0.06 * wave)
      : (h * point.y + point.speed * t) % h;
    const px = rx;
    const py = ry;

    let brightness = 1;
    if (snow) {
      const light = illumination(dominant, rx / w, ry / h);
      const baseBrightness = spec.isDark ? 0.59 : 0.8;
      brightness = baseBrightness + light * 0.34;
    }
    let alpha = brightness * (0.44 + 0.35 * point.y) * fade(ry / h, 0.75, 0.96);
    if (rx < w * 0.48 && ry < h * 0.64) alpha *= 0.36;
    alpha = clamp(alpha, 0, 1);
    if (alpha <= 0.01) continue;

    const radius = point.radius;
    if (snow && index >= 76) {
      const rotation = t * 16;
      const color = withAlpha(SCENIC_WHITE, alpha);
      for (let k = 0; k < 3; k += 1) {
        const angle = (rotation + k * 60) * Math.PI / 180;
        const dx = Math.cos(angle) * radius;
        const dy = Math.sin(angle) * radius;
        strokePolyline(ctx, [[px - dx, py - dy], [px + dx, py + dy]], 0.85, color);
      }
    } else if (snow) {
      fillCircle(ctx, px, py, radius, withAlpha(SCENIC_WHITE, alpha));
    } else if (fireflies) {
      fillCircle(ctx, px, py, radius * 1.6, withAlpha(hexToColor('#FFED84'), alpha * 0.28));
      const coreR = radius * 0.45;
      fillCircle(ctx, px, py, coreR, withAlpha(hexToColor('#FFFFAA'), alpha * (0.6 + 0.4 * wave)));
    } else {
      let color;
      if (spec.season === SEASON.SPRING) {
        color = hexToColor('#FFCCDC');
      } else if (spec.season === SEASON.AUTUMN) {
        color = index % 2 === 0 ? hexToColor('#FFAB42') : hexToColor('#FF7144');
      } else {
        color = hexToColor('#A8E995');
      }
      const rotation = t * 40 + point.phase * 90;
      const sx = radius * (0.72 + 0.28 * wave);
      withRotate(ctx, rotation, px, py, () => {
        fillRect(ctx, px - sx, py - radius * 0.65, sx * 2, radius * 1.3, Math.min(sx, radius * 0.65), withAlpha(color, alpha));
      });
    }
  }
}

/**
 * 绘制完整风景画。
 * @param {CanvasRenderingContext2D} ctx
 * @param {number} w CSS 像素宽
 * @param {number} h CSS 像素高
 * @param {object} spec 风景规格
 * @param {object} colors 调色板
 * @param {number} t 动画时间（秒）
 * @param {{festival?: HTMLImageElement, winter?: HTMLImageElement, summer?: HTMLImageElement}} images
 */
export function drawScenicLandscape(ctx, w, h, spec, colors, t, images = {}) {
  if (w <= 0 || h <= 0) return;
  const geometry = getScenicGeometry(spec, w, h);
  const aspect = w / Math.max(h, 1);
  const layout = computeCelestialLayout(spec, aspect);
  const source = layout.dominant();

  clipRect(ctx, 0, 0, w, h, 0, () => {
    // 1. 天空四段渐变
    ctx.fillStyle = verticalGradient(ctx, 0, 0, h, [
      { color: colors.sky, at: 0 },
      { color: colors.middle, at: 0.42 },
      { color: colors.horizon, at: 0.8 },
      { color: colors.base, at: 1 }
    ]);
    ctx.fillRect(0, 0, w, h);

    // 2. 星空、银河、云层、流星/飞鸟
    drawSkyAtmosphere(ctx, w, h, geometry, spec, colors, layout, source, t);

    // 3. 天体（月亮与太阳，含真实月相裁切与径向光晕）
    drawCelestialBodies(ctx, w, h, spec, layout, t);

    // 4. 四层远山、松林、冬季山脊积雪与轮廓高光
    for (let layerIndex = 0; layerIndex < 4; layerIndex += 1) {
      const layer = geometry.layers[layerIndex];
      const target = layerIndex >= 2 ? colors.leaves : colors.middle;
      const shadeColor = lerpColor(colors.horizon, target, 0.39 + layerIndex * 0.16);
      const stops = [
        { color: lerpColor(shadeColor, colors.base, 0.17 * layerIndex), at: 0.52 },
        { color: colors.horizon, at: Math.min(1, 1.08 - 0.05 * layerIndex) }
      ];
      fillPathGradient(ctx, layer.ridge, layer.ridgeMinY, layer.ridgeMaxY, stops);
      if (layerIndex >= 2) {
        fillPathGradient(ctx, layer.trees, layer.treeMinY, layer.treeMaxY, stops);
      }
      if (layerIndex < 2 && spec.snowEnabled) {
        fillPath(ctx, layer.ice, withAlpha(SCENIC_WHITE, 0.12 + 0.18 * source.glow));
      }
      if (layerIndex < 2 && source.glow > 0.02) {
        strokePath(ctx, layer.crest, 0.9, withAlpha(source.color, 0.55 * source.glow));
      }
    }

    // 5. 湖面反光与动态波纹
    const waterY = h * 0.781;
    const waterH = h - waterY;
    ctx.fillStyle = verticalGradient(ctx, 0, waterY, h, [
      { color: lerpColor(colors.horizon, SCENIC_WHITE, 0.42), at: 0 },
      { color: colors.middle, at: 0.55 },
      { color: colors.base, at: 1 }
    ]);
    ctx.fillRect(0, waterY, w, waterH);

    for (let i = 0; i < geometry.dots.length; i += 1) {
      const dot = geometry.dots[i];
      const orb = i % 2 === 0 ? layout.sun : layout.moon;
      let u = dot.x;
      if (i < 90) u = orb.x + (dot.x - 0.5) * (0.06 + 0.29 * dot.y);
      const px = u * w + Math.sin(t + dot.a * 13) * 4;
      const py = waterY + dot.y * waterH;
      const shimmer = 0.5 + 0.5 * Math.sin(dot.b * 31 + t * (1 + dot.a));
      const color = i < 90
        ? withAlpha(orb.color, 0.93 * orb.glow * orb.opacity * shimmer)
        : withAlpha(SCENIC_WHITE, (0.26 - 0.16 * colors.stars) * shimmer);
      if (color.a > 0) {
        const lineWidth = 2 + 14 * dot.a * shimmer;
        line(ctx, px, py, px + lineWidth, py, 0.35 + dot.b, color);
      }
      if (spec.snowEnabled && i % 18 === 0) {
        strokePolyline(ctx, [[px, py], [px + 14, py + 3]], 0.5, withAlpha(SCENIC_WHITE, 0.23));
      }
    }

    // 6. 前景树岸、校园主楼钟楼剪影与冬季雪屋
    if (!spec.vacationTheme) {
      drawScenicShore(ctx, w, h, geometry, spec, colors, source, t);
    }

    // 7. 节日全景氛围特效与右侧节日插画，或寒暑假专属滑雪/冲浪场景
    if (spec.festivalId) {
      drawFestivalPanorama(ctx, w, h, spec, t, images.festival);
    } else if (spec.vacationTheme === 'winter') {
      drawWinterSkiScene(ctx, w, h, spec, colors, t, images.winter);
    } else if (spec.vacationTheme === 'summer') {
      drawSummerSurfScene(ctx, w, h, spec, colors, t, images.summer);
    }

    // 8. 季节飘落粒子
    drawSeasonalParticles(ctx, w, h, geometry, spec, layout, t);

    // 9. 左侧可读性暗角遮罩 + 底部柔和渐隐至 colors.base，与下方课程区完全融合
    ctx.fillStyle = horizontalGradient(ctx, 0, w, 0, [
      { color: withAlpha(colors.base, 0.72), at: 0 },
      { color: withAlpha(colors.base, 0.46), at: 0.34 },
      { color: withAlpha(colors.base, 0), at: 0.62 }
    ]);
    ctx.fillRect(0, 0, w, h);

    ctx.fillStyle = verticalGradient(ctx, 0, 0, h, [
      { color: withAlpha(colors.base, 0), at: 0.74 },
      { color: withAlpha(colors.base, 0.62), at: 0.9 },
      { color: colors.base, at: 1 }
    ]);
    ctx.fillRect(0, 0, w, h);
  });
}
