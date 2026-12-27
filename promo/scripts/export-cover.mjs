#!/usr/bin/env node
/**
 * 宣传片配套封面导出脚本（3:4 小红书封面 + 9:16 抖音/视频号封面）
 * 复用片内真实渲染的脱敏实机素材与吉祥物，产出到 promo/out/cover-3x4.png 与 cover-9x16.png。
 */
import fs from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const promoRoot = path.resolve(__dirname, '..');
const repoRoot = path.resolve(promoRoot, '..');
const outDir = path.join(promoRoot, 'out');
fs.mkdirSync(outDir, { recursive: true });

const requireFromWeb = createRequire(path.join(repoRoot, 'web', 'package.json'));
const { chromium } = requireFromWeb('playwright-core');

const exe = [
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
].find((p) => fs.existsSync(p));

const toDataUri = (rel) => {
  const full = path.join(promoRoot, rel);
  const ext = path.extname(full).slice(1).toLowerCase();
  const mime = ext === 'svg' ? 'image/svg+xml' : ext === 'jpg' ? 'image/jpeg' : 'image/png';
  return `data:${mime};base64,${fs.readFileSync(full).toString('base64')}`;
};

function buildHtml(width, height) {
  const isTall = height / width > 1.5;
  const fontUri = `data:font/ttf;base64,${fs.readFileSync(path.join(promoRoot, 'assets/fonts/NotoSansSC-VF.ttf')).toString('base64')}`;
  return `<!DOCTYPE html><html><head><meta charset="utf-8"><style>
    @font-face { font-family: "NotoSansSC"; src: url("${fontUri}") format("truetype"); font-weight: 100 900; }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      width: ${width}px; height: ${height}px; overflow: hidden;
      background: radial-gradient(circle at 50% 24%, #1d356b 0%, #0b1224 72%);
      font-family: "NotoSansSC", sans-serif; color: #fff; position: relative;
    }
    .grid {
      position: absolute; inset: 0;
      background-image: linear-gradient(rgba(96,165,250,0.08) 1px, transparent 1px), linear-gradient(90deg, rgba(96,165,250,0.08) 1px, transparent 1px);
      background-size: 64px 64px;
    }
    .top {
      position: relative; z-index: 5; text-align: center;
      padding: ${isTall ? '240px 80px 0' : '110px 72px 0'};
    }
    .badge {
      display: inline-flex; align-items: center; gap: 12px;
      padding: 10px 28px; border-radius: 999px;
      background: rgba(59,111,232,0.28); border: 1.5px solid rgba(147,197,253,0.55);
      color: #bfdbfe; font-size: 30px; font-weight: 800; margin-bottom: 24px;
    }
    .badge img { width: 38px; height: 38px; border-radius: 10px; }
    h1 { font-size: ${isTall ? '84px' : '78px'}; font-weight: 900; line-height: 1.12; }
    p { margin-top: 16px; font-size: 38px; font-weight: 700; color: #7dd3fc; }
    .stage {
      position: absolute; left: 64px; right: 64px; bottom: ${isTall ? '180px' : '84px'};
      display: flex; align-items: flex-end; justify-content: center; gap: 28px; z-index: 4;
    }
    .phone {
      width: ${isTall ? '470px' : '410px'}; padding: 14px; border-radius: 52px;
      background: linear-gradient(155deg, rgba(148,163,184,0.45), rgba(15,23,42,0.96));
      box-shadow: 0 32px 84px rgba(0,0,0,0.65);
    }
    .phone img { width: 100%; border-radius: 40px; display: block; }
    .side {
      width: ${isTall ? '420px' : '460px'}; display: flex; flex-direction: column; gap: 20px;
    }
    .shot {
      border-radius: 26px; overflow: hidden; border: 1.5px solid rgba(147,197,253,0.35);
      box-shadow: 0 24px 60px rgba(0,0,0,0.55);
    }
    .shot img { width: 100%; display: block; }
  </style></head><body>
    <div class="grid"></div>
    <div class="top">
      <div class="badge"><img src="${toDataUri('assets/brand/mascot.png')}" /> BetterHRBUST v2.3.0 · 免费开源</div>
      <h1>BetterHRBUST<br/>全平台教务重塑</h1>
      <p>课视图滑卡 · 超级岛提醒 · AI 助手 · 六端同源</p>
    </div>
    <div class="stage">
      <div class="phone"><img src="${toDataUri('assets/screens/android/android-dashboard-light.png')}" /></div>
      <div class="side">
        <div class="shot" style="background:#0f172a;padding:12px;"><img src="${toDataUri('assets/screens/island/island-expanded-clean.png')}" /></div>
        <div class="shot"><img src="${toDataUri('assets/screens/desktop/desktop-dashboard-dark.png')}" /></div>
      </div>
    </div>
  </body></html>`;
}

async function main() {
  const browser = await chromium.launch({ headless: true, executablePath: exe });
  try {
    for (const [name, w, h] of [
      ['cover-3x4.png', 1200, 1600],
      ['cover-9x16.png', 1080, 1920]
    ]) {
      const page = await browser.newPage({ viewport: { width: w, height: h }, deviceScaleFactor: 1 });
      await page.setContent(buildHtml(w, h));
      await page.evaluate(() => document.fonts?.ready);
      const outPath = path.join(outDir, name);
      await page.screenshot({ path: outPath });
      console.log(`[cover] exported ${outPath}`);
      await page.close();
    }
  } finally {
    await browser.close();
  }
}

main().catch((err) => {
  console.error(err);
  process.exitCode = 1;
});
