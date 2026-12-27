#!/usr/bin/env node
/**
 * BetterHRBUST 宣传片多端模拟脱敏素材一键重采与导入脚本
 *
 * 1. Desktop (MD3E Go + mygo)  -> 调用 desktop/cmd/preview-render 现场重采（100% 模拟脱敏）
 * 2. TUI (Go + Bubble Tea v2)  -> 调用 tui/cmd/preview-render + Edge 2x 渲染（100% 模拟脱敏）
 * 3. Web (Vue 3)               -> 调用 promo/scripts/capture-web.mjs（100% 模拟脱敏）
 * 4. Android (Kotlin + Compose)-> 通过 adb 调用 NativePreviewTest 脱敏种子真机重采（若设备不可用则回退）
 * 5. iOS / 超级岛 / 品牌资产     -> 导入仓库已审计脱敏的最新版资源
 * 6. 生成 promo/assets/manifest.json 供审片与溯源
 */
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const promoRoot = path.resolve(__dirname, '..');
const repoRoot = path.resolve(promoRoot, '..');
const assetsRoot = path.join(promoRoot, 'assets');
const screensRoot = path.join(assetsRoot, 'screens');
const brandRoot = path.join(assetsRoot, 'brand');

const args = new Set(process.argv.slice(2));
const only = (flag) => args.size === 0 || args.has(flag);

for (const dir of [
  brandRoot,
  path.join(screensRoot, 'desktop'),
  path.join(screensRoot, 'tui'),
  path.join(screensRoot, 'web'),
  path.join(screensRoot, 'android'),
  path.join(screensRoot, 'ios'),
  path.join(screensRoot, 'island')
]) {
  fs.mkdirSync(dir, { recursive: true });
}

const manifest = {
  generatedAt: new Date().toISOString(),
  desensitizedPolicy: 'All captured assets use synthetic mock academic data (no real PII).',
  sources: {}
};

function recordDir(group, dir, mode, note) {
  const files = fs.existsSync(dir)
    ? fs.readdirSync(dir).filter((f) => /\.(png|jpe?g|webp|svg)$/i.test(f)).sort()
    : [];
  manifest.sources[group] = {
    mode,
    note,
    count: files.length,
    files: files.map((f) => ({
      file: f,
      bytes: fs.statSync(path.join(dir, f)).size
    }))
  };
}

// 1. Desktop (Go native preview-render)
function captureDesktop() {
  console.log('\n=== [1/5] Desktop (Go + mygo preview-render) ===');
  const outDir = path.join(screensRoot, 'desktop');
  execFileSync('go', ['run', './cmd/preview-render', '-out', outDir], {
    cwd: path.join(repoRoot, 'desktop'),
    stdio: 'inherit'
  });
  recordDir('desktop', outDir, 'fresh-captured', 'desktop/cmd/preview-render synthetic mock data');
}

// 2. TUI (Go preview-render -> HTML -> Edge 2x PNG)
const ANSI_16 = [
  '#1f2328', '#cf222e', '#1a7f37', '#9a6700', '#0969da', '#8250df', '#1b7c83', '#6e7781',
  '#57606a', '#ff8182', '#4ac26b', '#d4a72c', '#54aeff', '#d2a8ff', '#56d4dd', '#f0f6fc'
];

function xterm256(n) {
  if (n < 16) return ANSI_16[n];
  if (n >= 232) {
    const v = 8 + (n - 232) * 10;
    return `rgb(${v},${v},${v})`;
  }
  const idx = n - 16;
  const r = Math.floor(idx / 36);
  const g = Math.floor((idx % 36) / 6);
  const b = idx % 6;
  const map = (v) => (v === 0 ? 0 : 55 + v * 40);
  return `rgb(${map(r)},${map(g)},${map(b)})`;
}

function escapeHtml(text) {
  return text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');
}

function ansiToHtml(ansi) {
  const clean = ansi.replace(/\x1b\[[0-9;?]+\.\.$/, '…')
    .replace(/\x1b\[[0-9;?]*[A-HJKSTfhlmnpqrsu]/g, (seq) => (seq.endsWith('m') ? seq : ''));
  const parts = clean.split(/(\x1b\[[0-9;]*m)/g);
  let state = { fg: null, bg: null, bold: false, dim: false, underline: false, reverse: false };
  let html = '';
  let spanOpen = false;

  const openSpan = () => {
    let fg = state.fg;
    let bg = state.bg;
    if (state.reverse) [fg, bg] = [bg || 'var(--term-bg)', fg || 'var(--term-fg)'];
    const styles = [];
    if (fg) styles.push(`color:${fg}`);
    if (bg) styles.push(`background:${bg}`);
    if (state.bold) styles.push('font-weight:700');
    if (state.dim) styles.push('opacity:0.68');
    if (state.underline) styles.push('text-decoration:underline');
    return styles.length ? `<span style="${styles.join(';')}">` : '';
  };

  for (const part of parts) {
    if (!part) continue;
    if (part.startsWith('\x1b[') && part.endsWith('m')) {
      const codes = part.slice(2, -1).split(';').map((s) => (s === '' ? 0 : Number(s)));
      for (let i = 0; i < codes.length; i++) {
        const c = codes[i];
        if (c === 0) state = { fg: null, bg: null, bold: false, dim: false, underline: false, reverse: false };
        else if (c === 1) state.bold = true;
        else if (c === 2) state.dim = true;
        else if (c === 4) state.underline = true;
        else if (c === 7) state.reverse = true;
        else if (c === 22) { state.bold = false; state.dim = false; }
        else if (c === 24) state.underline = false;
        else if (c === 27) state.reverse = false;
        else if (c === 39) state.fg = null;
        else if (c === 49) state.bg = null;
        else if (c >= 30 && c <= 37) state.fg = ANSI_16[c - 30];
        else if (c >= 90 && c <= 97) state.fg = ANSI_16[c - 90 + 8];
        else if (c >= 40 && c <= 47) state.bg = ANSI_16[c - 40];
        else if (c >= 100 && c <= 107) state.bg = ANSI_16[c - 100 + 8];
        else if (c === 38 || c === 48) {
          const isFg = c === 38;
          const mode = codes[i + 1];
          if (mode === 5 && i + 2 < codes.length) {
            const val = xterm256(codes[i + 2]);
            if (isFg) state.fg = val; else state.bg = val;
            i += 2;
          } else if (mode === 2 && i + 4 < codes.length) {
            const val = `rgb(${codes[i + 2]},${codes[i + 3]},${codes[i + 4]})`;
            if (isFg) state.fg = val; else state.bg = val;
            i += 4;
          }
        }
      }
      if (spanOpen) { html += '</span>'; spanOpen = false; }
      const next = openSpan();
      if (next) { html += next; spanOpen = true; }
    } else {
      html += escapeHtml(part);
    }
  }
  if (spanOpen) html += '</span>';
  return html;
}

async function captureTui() {
  console.log('\n=== [2/5] TUI (Go Bubble Tea v2 preview-render) ===');
  const outDir = path.join(screensRoot, 'tui');
  const rawJson = execFileSync('go', ['run', './cmd/preview-render'], {
    cwd: path.join(repoRoot, 'tui'),
    encoding: 'utf8',
    maxBuffer: 64 * 1024 * 1024
  });
  const frames = JSON.parse(rawJson);

  const requireFromWeb = createRequire(path.join(repoRoot, 'web', 'package.json'));
  const { chromium } = requireFromWeb('playwright-core');
  const exe = [
    'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
  ].find((p) => fs.existsSync(p));

  const browser = await chromium.launch({ headless: true, executablePath: exe });
  try {
    const page = await browser.newPage({ viewport: { width: 1200, height: 820 }, deviceScaleFactor: 2 });
    for (const frame of frames) {
      const isDark = frame.theme === 'dark';
      const bg = isDark ? '#0e1116' : '#f7f9fc';
      const chromeBg = isDark ? '#161b22' : '#eaeef3';
      const border = isDark ? '#2a313b' : '#d8dee6';
      const fg = isDark ? '#e6edf3' : '#1f2328';
      const titleColor = isDark ? '#8b949e' : '#57606a';
      await page.setContent(`<!DOCTYPE html><html><head><meta charset="utf-8" /><style>
        :root { --term-bg: ${bg}; --term-fg: ${fg}; }
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body { background: ${bg}; color: ${fg}; font-family: "Cascadia Mono","Consolas","Sarasa Mono SC","Microsoft YaHei Mono",monospace; display: inline-block; }
        .term-window { display: inline-block; background: ${bg}; border: 1px solid ${border}; border-radius: 14px; overflow: hidden; }
        .term-bar { height: 34px; background: ${chromeBg}; border-bottom: 1px solid ${border}; display: flex; align-items: center; padding: 0 14px; gap: 7px; }
        .win-controls { margin-left:auto; font:14px "Segoe UI", sans-serif; }
        .term-title { margin-left: 10px; font-size: 12px; color: ${titleColor}; font-family: "Segoe UI","Microsoft YaHei",sans-serif; }
        pre.term-body { padding: 14px 18px; font: 13px/16.75px Consolas, monospace; white-space: pre; font-variant-ligatures: none; }
        .cell { display: inline-block; vertical-align: top; height: 16.75px; }
      </style></head><body><div class="term-window"><div class="term-bar">
        <span>&gt;_</span>
        <span class="term-title">BetterHRBUST TUI — ${frame.screen}</span>
        <span class="win-controls">─　　 □　　 ×</span>
      </div><pre class="term-body">${ansiToHtml(frame.ansi)}</pre></div></body></html>`);
      // Use terminal cells for the full 128 × 36 viewport. Browser CJK fallback
      // fonts would otherwise give the box-drawing characters double width.
      await page.locator('.term-body').evaluate(pre => {
        const walker = document.createTreeWalker(pre, NodeFilter.SHOW_TEXT);
        const runs = [];
        while (walker.nextNode()) runs.push(walker.currentNode);
        for (const node of runs) {
          const fragment = document.createDocumentFragment();
          for (const ch of node.data) {
            if (ch === '\n') { fragment.append(ch); continue; }
            const cell = document.createElement('span');
            cell.className = 'cell';
            cell.style.width = /[\u2e80-\u9fff\uf900-\ufaff\uff01-\uff60]/u.test(ch) ? '16px' : '8px';
            cell.textContent = ch;
            fragment.append(cell);
          }
          node.replaceWith(fragment);
        }
      });
      const el = await page.$('.term-window');
      const fileName = `tui-${frame.screen}-${frame.theme}.png`;
      const outPath = path.join(outDir, fileName);
      await el.screenshot({ path: outPath });
      console.log(`[tui] captured ${fileName}`);
    }
  } finally {
    await browser.close();
  }
  recordDir('tui', outDir, 'fresh-captured', 'tui/cmd/preview-render synthetic mock data');
}

// 3. Web (Vue 3 full mock seed)
function captureWeb() {
  console.log('\n=== [3/5] Web (Vue 3 Playwright desensitized seed) ===');
  const outDir = path.join(screensRoot, 'web');
  execFileSync(process.execPath, [path.join(__dirname, 'capture-web.mjs')], {
    cwd: promoRoot,
    stdio: 'inherit'
  });
  recordDir('web', outDir, 'fresh-captured', 'promo/scripts/capture-web.mjs synthetic mock data');
}

// 4. Android (ADB NativePreviewTest live capture, fallback if unavailable)
async function captureAndroid() {
  console.log('\n=== [4/5] Android (ADB NativePreviewTest desensitized seed) ===');
  const outDir = path.join(screensRoot, 'android');
  const fallbackDir = path.join(repoRoot, 'landing', 'public', 'screenshots');

  const rawAdb = (...a) => execFileSync('adb', a, { encoding: 'utf8' });
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

  try {
    const devOut = rawAdb('devices');
    const onlineLine = devOut.split(/\r?\n/).find((line) => /\tdevice\b/.test(line));
    if (!onlineLine) throw new Error('No online adb device found');
    const serial = onlineLine.split(/\s+/)[0];
    const adb = (...a) => execFileSync('adb', ['-s', serial, ...a], { encoding: 'utf8' });
    console.log(`[android] using device ${serial}`);

    const instOut = adb('shell', 'pm', 'list', 'instrumentation');
    let pkg = 'com.glassous.betterhrbust.debug.widgetpreview';
    if (!instOut.includes(`${pkg}.test/`)) {
      if (instOut.includes('com.glassous.betterhrbust.debug.test/')) {
        pkg = 'com.glassous.betterhrbust.debug';
      } else {
        throw new Error('Preview instrumentation test APK not installed on device');
      }
    }
    const pkgList = adb('shell', 'pm', 'list', 'packages', pkg);
    const hasAppPkg = pkgList.split(/\r?\n/).some((l) => l.trim() === `package:${pkg}`);
    if (!hasAppPkg) {
      throw new Error(`Target package ${pkg} not installed on device`);
    }

    const runner = `${pkg}.test/androidx.test.runner.AndroidJUnitRunner`;
    const activity = `${pkg}/com.glassous.betterhrbust.MainActivity`;

    const launchTab = (tab, extra = []) =>
      adb('shell', 'am', 'start', '-W', '-n', activity, '--ei', 'com.glassous.betterhrbust.extra.OPEN_TAB', String(tab), ...extra);
    const ensureForeground = async (tab, extra = []) => {
      for (let attempt = 0; attempt < 3; attempt++) {
        const focus = adb('shell', 'dumpsys', 'window');
        const focusedLine = focus.split(/\r?\n/).find((l) => l.includes('mCurrentFocus') || l.includes('mFocusedApp')) || '';
        if (focusedLine.includes(pkg)) return;
        launchTab(tab, extra);
        await sleep(3200);
      }
    };
    const grab = async (filename, tab = 0, extra = []) => {
      await ensureForeground(tab, extra);
      adb('shell', 'screencap', '-p', '/sdcard/betterhrbust_promo.png');
      adb('pull', '/sdcard/betterhrbust_promo.png', path.join(outDir, filename));
      console.log(`[android] captured ${filename}`);
    };

    for (const mode of ['light', 'dark']) {
      const method = mode === 'dark' ? 'seedLandingDark' : 'seedLandingLight';
      const testRes = adb('shell', 'am', 'instrument', '-w', '-e', 'class', `com.glassous.betterhrbust.NativePreviewTest#${method}`, runner);
      if (!testRes.includes('OK (')) {
        throw new Error(`Instrumentation ${method} did not report OK:\n${testRes}`);
      }
      adb('shell', 'am', 'force-stop', pkg);
      await sleep(700);
      launchTab(0);
      await sleep(4200);
      await grab(`android-dashboard-${mode}.png`, 0);

      launchTab(1);
      await sleep(2800);
      await grab(`android-timetable-${mode}.png`, 1);

      launchTab(2, ['--ei', 'com.glassous.betterhrbust.extra.PREVIEW_SUB_TAB', '0']);
      await sleep(2800);
      await grab(`android-scores-${mode}.png`, 2, ['--ei', 'com.glassous.betterhrbust.extra.PREVIEW_SUB_TAB', '0']);

      launchTab(2, ['--ei', 'com.glassous.betterhrbust.extra.PREVIEW_SUB_TAB', '1']);
      await sleep(2800);
      await grab(`android-exams-${mode}.png`, 2, ['--ei', 'com.glassous.betterhrbust.extra.PREVIEW_SUB_TAB', '1']);

      launchTab(3);
      await sleep(2800);
      await grab(`android-mine-${mode}.png`, 3);

      adb('shell', 'am', 'force-stop', pkg);
      await sleep(700);
      launchTab(0, ['--ez', 'com.glassous.betterhrbust.extra.PREVIEW_OPEN_AI', 'true']);
      await sleep(4000);
      await grab(`android-ai-${mode}.png`, 0, ['--ez', 'com.glassous.betterhrbust.extra.PREVIEW_OPEN_AI', 'true']);

      for (const [routeKey, fileKey] of [
        ['program', 'program'],
        ['resources', 'resources'],
        ['process', 'process'],
        ['profile', 'profile'],
        ['courses', 'courses']
      ]) {
        adb('shell', 'am', 'force-stop', pkg);
        await sleep(700);
        launchTab(0, ['--es', 'com.glassous.betterhrbust.extra.PREVIEW_ROUTE', routeKey]);
        await sleep(4000);
        await grab(`android-${fileKey}-${mode}.png`, 0, ['--es', 'com.glassous.betterhrbust.extra.PREVIEW_ROUTE', routeKey]);
      }

      adb('shell', 'am', 'force-stop', pkg);
      await sleep(700);
      launchTab(0, ['--ez', 'com.glassous.betterhrbust.extra.PREVIEW_OPEN_NOTICES', 'true']);
      await sleep(4000);
      await grab(`android-notices-${mode}.png`, 0, ['--ez', 'com.glassous.betterhrbust.extra.PREVIEW_OPEN_NOTICES', 'true']);
    }
    adb('shell', 'rm', '-f', '/sdcard/betterhrbust_promo.png');
    adb('shell', 'am', 'force-stop', pkg);
    recordDir('android', outDir, 'fresh-captured-adb', `Live ADB capture via ${pkg} NativePreviewTest mock seed`);
  } catch (err) {
    console.warn(`[android] Live ADB capture skipped/failed (${err.message}). Falling back to verified desensitized landing screenshots.`);
    for (const f of fs.readdirSync(fallbackDir)) {
      if (f.startsWith('android-') && f.endsWith('.png')) {
        fs.copyFileSync(path.join(fallbackDir, f), path.join(outDir, f));
      }
    }
    recordDir('android', outDir, 'imported-verified-fallback', `Fallback from landing/public/screenshots (${err.message})`);
  }
}

// 5. Import verified desensitized iOS, Island, and Brand assets
function syncStaticVerified() {
  console.log('\n=== [5/5] Syncing verified iOS, Super Island, and Brand assets ===');
  const landingShots = path.join(repoRoot, 'landing', 'public', 'screenshots');
  const iosOut = path.join(screensRoot, 'ios');
  for (const f of fs.readdirSync(landingShots)) {
    if (f.startsWith('ios-') && f.endsWith('.png')) {
      fs.copyFileSync(path.join(landingShots, f), path.join(iosOut, f));
    }
  }
  recordDir('ios', iosOut, 'imported-verified', 'Desensitized iOS/iPad screenshots from landing/public/screenshots');

  const posterPublic = path.join(repoRoot, 'poster', 'public');
  const islandOut = path.join(screensRoot, 'island');
  execFileSync('python', [path.join(__dirname, 'crop-island.py')], { cwd: promoRoot, stdio: 'inherit' });
  recordDir('island', islandOut, 'cropped-pure-card', 'Pure rounded Super Island card/capsule PNGs (zero desktop wallpaper)');

  // 确保本地中文字体就绪（不入库，按需从 Windows 字体库复制）
  const fontsDir = path.join(assetsRoot, 'fonts');
  fs.mkdirSync(fontsDir, { recursive: true });
  const fontDest = path.join(fontsDir, 'NotoSansSC-VF.ttf');
  const winFont = 'C:\\Windows\\Fonts\\NotoSansSC-VF.ttf';
  if (!fs.existsSync(fontDest) && fs.existsSync(winFont)) {
    fs.copyFileSync(winFont, fontDest);
  }

  const landingPublic = path.join(repoRoot, 'landing', 'public');
  const brandCopies = [
    [path.join(repoRoot, 'docs', 'assets', 'mascot.png'), 'mascot.png'],
    [path.join(posterPublic, '门户.png'), 'portal-legacy.png'],
    [path.join(landingPublic, 'Android_logo.svg'), 'Android_logo.svg'],
    [path.join(landingPublic, 'Apple_logo.svg'), 'Apple_logo.svg'],
    [path.join(landingPublic, 'Windows_logo.svg'), 'Windows_logo.svg'],
    [path.join(landingPublic, 'Linux_logo.svg'), 'Linux_logo.svg'],
    [path.join(landingPublic, 'Tampermonkey_logo.svg'), 'Tampermonkey_logo.svg'],
    [path.join(landingPublic, 'Terminal_logo.svg'), 'Terminal_logo.svg']
  ];
  for (const [src, destName] of brandCopies) {
    if (fs.existsSync(src)) fs.copyFileSync(src, path.join(brandRoot, destName));
  }
  recordDir('brand', brandRoot, 'imported-official', 'Official BetterHRBUST mascot, platform SVGs, and public portal reference');
}

async function main() {
  if (only('--desktop')) captureDesktop();
  if (only('--tui')) await captureTui();
  if (only('--web')) captureWeb();
  if (only('--android')) await captureAndroid();
  if (only('--static')) syncStaticVerified();

  const manifestPath = path.join(assetsRoot, 'manifest.json');
  fs.writeFileSync(manifestPath, JSON.stringify(manifest, null, 2), 'utf8');
  console.log(`\nAsset refresh complete! Manifest written to ${manifestPath}`);
}

main().catch((err) => {
  console.error(err);
  process.exitCode = 1;
});
