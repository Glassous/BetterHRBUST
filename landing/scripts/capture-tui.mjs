import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const playwrightPath =
  process.env.PLAYWRIGHT_MODULE_PATH ||
  (() => {
    const candidates = [
      'playwright',
      'C:\\Users\\Ye Yongyan\\AppData\\Roaming\\npm\\node_modules\\@playwright\\cli\\node_modules\\playwright',
      'C:\\Users\\Ye Yongyan\\AppData\\Roaming\\npm\\node_modules\\playwright'
    ];
    for (const c of candidates) {
      try {
        return require.resolve(c);
      } catch {}
    }
    return 'playwright';
  })();

const { chromium } = require(playwrightPath);

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const landingDir = path.resolve(__dirname, '..');
const tuiDir = path.resolve(landingDir, '../tui');
const outputDir = path.resolve(landingDir, 'public/screenshots');
fs.mkdirSync(outputDir, { recursive: true });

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
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;');
}

function ansiToHtml(ansi) {
  const clean = ansi.replace(/\x1b\[[0-9;?]*[A-HJKSTfhlmnpqrsu]/g, (seq) =>
    seq.endsWith('m') ? seq : ''
  );
  const parts = clean.split(/(\x1b\[[0-9;]*m)/g);
  let state = { fg: null, bg: null, bold: false, dim: false, underline: false, reverse: false };
  let html = '';

  const openSpan = () => {
    let fg = state.fg;
    let bg = state.bg;
    if (state.reverse) {
      [fg, bg] = [bg || 'var(--term-bg)', fg || 'var(--term-fg)'];
    }
    const styles = [];
    if (fg) styles.push(`color:${fg}`);
    if (bg) styles.push(`background:${bg}`);
    if (state.bold) styles.push('font-weight:700');
    if (state.dim) styles.push('opacity:0.68');
    if (state.underline) styles.push('text-decoration:underline');
    return styles.length ? `<span style="${styles.join(';')}">` : '';
  };

  let spanOpen = false;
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
      if (spanOpen) {
        html += '</span>';
        spanOpen = false;
      }
      const next = openSpan();
      if (next) {
        html += next;
        spanOpen = true;
      }
    } else {
      html += escapeHtml(part);
    }
  }
  if (spanOpen) html += '</span>';
  return html;
}

const rawJson = execFileSync('go', ['run', './cmd/preview-render'], {
  cwd: tuiDir,
  encoding: 'utf8',
  maxBuffer: 64 * 1024 * 1024
});
const frames = JSON.parse(rawJson);

const browser = await chromium.launch({ channel: 'msedge', headless: true });
try {
  const page = await browser.newPage({
    viewport: { width: 1200, height: 820 },
    deviceScaleFactor: 2
  });

  for (const frame of frames) {
    const isDark = frame.theme === 'dark';
    const bg = isDark ? '#0e1116' : '#f7f9fc';
    const chromeBg = isDark ? '#161b22' : '#eaeef3';
    const border = isDark ? '#2a313b' : '#d8dee6';
    const fg = isDark ? '#e6edf3' : '#1f2328';
    const titleColor = isDark ? '#8b949e' : '#57606a';
    const contentHtml = ansiToHtml(frame.ansi);

    await page.setContent(`<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<style>
  :root { --term-bg: ${bg}; --term-fg: ${fg}; }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: ${bg};
    color: ${fg};
    font-family: "Cascadia Mono", "Consolas", "Sarasa Mono SC", "Noto Sans Mono CJK SC", "Microsoft YaHei Mono", monospace;
    display: inline-block;
  }
  .term-window {
    display: inline-block;
    background: ${bg};
    border: 1px solid ${border};
    border-radius: 12px;
    overflow: hidden;
  }
  .term-bar {
    height: 34px;
    background: ${chromeBg};
    border-bottom: 1px solid ${border};
    display: flex;
    align-items: center;
    padding: 0 14px;
    gap: 7px;
  }
  .dot { width: 10px; height: 10px; border-radius: 50%; display: inline-block; }
  .dot-r { background: #ff5f56; }
  .dot-y { background: #ffbd2e; }
  .dot-g { background: #27c93f; }
  .term-title {
    margin-left: 10px;
    font-size: 12px;
    color: ${titleColor};
    font-family: "Segoe UI", "Microsoft YaHei", sans-serif;
  }
  pre.term-body {
    padding: 14px 18px;
    font-size: 13px;
    line-height: 1.35;
    white-space: pre;
    font-variant-ligatures: none;
  }
</style>
</head>
<body>
  <div class="term-window" id="shot">
    <div class="term-bar">
      <i class="dot dot-r"></i><i class="dot dot-y"></i><i class="dot dot-g"></i>
      <span class="term-title">BetterHRBUSTTUI — ${frame.screen}</span>
    </div>
    <pre class="term-body">${contentHtml}</pre>
  </div>
</body>
</html>`);

    const box = page.locator('#shot');
    const outPath = path.join(outputDir, `tui-${frame.screen}-${frame.theme}.png`);
    await box.screenshot({ path: outPath });
    console.log(`Saved ${path.relative(landingDir, outPath)}`);
  }
} finally {
  await browser.close();
}
