#!/usr/bin/env node
/**
 * BetterHRBUST 宣传片一键渲染封装脚本
 * 自动探测本机 Chrome / Edge 作为 HYPERFRAMES_BROWSER_PATH（避免首次从外网下载 chrome-headless-shell 失败），
 * 并自动补全 WinGet 安装的 FFmpeg PATH，最后用 ffprobe 打印成片校验信息。
 */
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const promoRoot = path.resolve(__dirname, '..');
const outDir = path.join(promoRoot, 'out');
fs.mkdirSync(outDir, { recursive: true });

const outputFile = process.argv[2] || 'out/betterhrbust-vertical-v2.3.0.mp4';
const quality = process.argv[3] || 'high';

const env = { ...process.env };

if (!env.HYPERFRAMES_BROWSER_PATH) {
  const browserCandidates = [
    'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe'
  ];
  const found = browserCandidates.find((p) => fs.existsSync(p));
  if (found) {
    env.HYPERFRAMES_BROWSER_PATH = found;
    console.log(`[render] using local browser: ${found}`);
  }
}

// 补全 WinGet 安装的 FFmpeg 路径（当前会话未重启终端时同样可用）
const wingetPkgs = path.join(env.LOCALAPPDATA || '', 'Microsoft', 'WinGet', 'Packages');
if (fs.existsSync(wingetPkgs)) {
  const ffDir = fs.readdirSync(wingetPkgs).find((d) => d.startsWith('Gyan.FFmpeg'));
  if (ffDir) {
    const sub = fs.readdirSync(path.join(wingetPkgs, ffDir)).find((d) => d.startsWith('ffmpeg-'));
    if (sub) {
      const binDir = path.join(wingetPkgs, ffDir, sub, 'bin');
      if (fs.existsSync(binDir)) {
        env.PATH = `${binDir}${path.delimiter}${env.PATH || ''}`;
      }
    }
  }
}

const isWin = process.platform === 'win32';
const npxCmd = isWin ? 'npx.cmd' : 'npx';
const res = spawnSync(
  npxCmd,
  ['hyperframes', 'render', '--output', outputFile, '--quality', quality],
  { cwd: promoRoot, env, stdio: 'inherit', shell: isWin }
);

if (res.status !== 0) {
  process.exit(res.status || 1);
}

const absOut = path.resolve(promoRoot, outputFile);
console.log(`\n=== FFprobe verification: ${absOut} ===`);
const probe = spawnSync(
  'ffprobe',
  [
    '-v', 'error',
    '-show_entries', 'format=duration,size,bit_rate:stream=codec_type,codec_name,width,height,r_frame_rate,nb_frames,sample_rate,channels',
    '-of', 'json',
    absOut
  ],
  { cwd: promoRoot, env, stdio: 'inherit', shell: isWin }
);
process.exit(probe.status || 0);
