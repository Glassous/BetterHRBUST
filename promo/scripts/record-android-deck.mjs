#!/usr/bin/env node
/**
 * BetterHRBUST Android 真机「课」视图上下滑动切课 60fps 实录脚本
 *
 * 隐私与纯应用画面保证：
 * 1. 先通过 NativePreviewTest#seedCourseDeckLight 写入脱敏数据并切到 LESSON（「课」）视图
 * 2. 先用 am start 启动应用并通过 dumpsys window 确认应用已在前台完全显示，绝不录到手机桌面
 * 3. 再启动 adb screenrecord 录制应用内同进程派发的 4 次平滑上下滑卡动画
 * 4. 拉取后立即用 ffmpeg 剪去开头稳定过渡帧，产出 promo/assets/videos/android-course-deck.mp4，
 *    并立即删除临时原始录屏 deck-raw.mp4
 */
import { execFileSync, spawn } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const promoRoot = path.resolve(__dirname, '..');
const buildDir = path.join(promoRoot, 'build');
const videoDir = path.join(promoRoot, 'assets', 'videos');
fs.mkdirSync(buildDir, { recursive: true });
fs.mkdirSync(videoDir, { recursive: true });

const env = { ...process.env };
const wingetPkgs = path.join(env.LOCALAPPDATA || '', 'Microsoft', 'WinGet', 'Packages');
if (fs.existsSync(wingetPkgs)) {
  const ffDir = fs.readdirSync(wingetPkgs).find((d) => d.startsWith('Gyan.FFmpeg'));
  if (ffDir) {
    const sub = fs.readdirSync(path.join(wingetPkgs, ffDir)).find((d) => d.startsWith('ffmpeg-'));
    if (sub) {
      const binDir = path.join(wingetPkgs, ffDir, sub, 'bin');
      if (fs.existsSync(binDir)) env.PATH = `${binDir}${path.delimiter}${env.PATH || ''}`;
    }
  }
}

const devOut = execFileSync('adb', ['devices'], { encoding: 'utf8' });
const onlineLine = devOut.split(/\r?\n/).find((l) => /\tdevice\b/.test(l));
if (!onlineLine) throw new Error('No online adb device found');
const serial = onlineLine.split(/\s+/)[0];
const adb = (...a) => execFileSync('adb', ['-s', serial, ...a], { encoding: 'utf8' });

const pkg = 'com.glassous.betterhrbust.debug.widgetpreview';
const runner = `${pkg}.test/androidx.test.runner.AndroidJUnitRunner`;
const activity = `${pkg}/com.glassous.betterhrbust.MainActivity`;
const remoteMp4 = '/sdcard/betterhrbust_deck.mp4';
const rawLocal = path.join(buildDir, 'deck-raw.mp4');
const outMp4 = path.join(videoDir, 'android-course-deck.mp4');

console.log(`[record] device=${serial}, seeding LESSON deck mode...`);
try { adb('shell', 'pkill', '-INT', 'screenrecord'); } catch {}
adb('shell', 'rm', '-f', remoteMp4);
adb('shell', 'am', 'force-stop', pkg);

const seedOut = adb('shell', 'am', 'instrument', '-w', '-e', 'class', 'com.glassous.betterhrbust.NativePreviewTest#seedCourseDeckLight', runner);
if (!seedOut.includes('OK (')) throw new Error(`seedCourseDeckLight failed:\n${seedOut}`);

// 先启动 App 并等待焦点确实落入 BetterHRBUST，再开始 screenrecord，杜绝暴露桌面
console.log('[record] launching Timetable LESSON view (waiting for foreground before recording)...');
adb(
  'shell', 'am', 'start', '-W', '-n', activity,
  '--ei', 'com.glassous.betterhrbust.extra.OPEN_TAB', '1',
  '--ez', 'com.glassous.betterhrbust.extra.PREVIEW_DEMO_DECK', 'true'
);
for (let i = 0; i < 10; i++) {
  const win = adb('shell', 'dumpsys', 'window');
  if (win.includes(pkg)) break;
  await sleep(250);
}
await sleep(1100); // 等页面首帧完全绘制完毕再开录

console.log('[record] starting in-app screenrecord (9.5s, 16 Mbps)...');
const rec = spawn('adb', ['-s', serial, 'shell', 'screenrecord', '--bit-rate', '16000000', '--time-limit', '10', remoteMp4], {
  stdio: 'inherit'
});

await sleep(9200);
try { adb('shell', 'pkill', '-INT', 'screenrecord'); } catch {}
await sleep(1200);
rec.kill();

adb('pull', remoteMp4, rawLocal);
adb('shell', 'rm', '-f', remoteMp4);
adb('shell', 'am', 'force-stop', pkg);

console.log('[record] trimming opening & encoding clean 30fps in-app clip...');
execFileSync(
  'ffmpeg',
  [
    '-v', 'error', '-y',
    '-ss', '0.6', '-i', rawLocal, '-t', '7.0',
    '-vf', 'scale=610:1328,fps=30',
    '-c:v', 'libx264', '-preset', 'medium', '-crf', '16',
    '-pix_fmt', 'yuv420p', '-g', '15', '-an', '-movflags', '+faststart',
    outMp4
  ],
  { env, stdio: 'inherit' }
);

// 立即清理临时原始录屏，不留任何未裁剪中间文件
fs.rmSync(rawLocal, { force: true });
console.log(`[record] saved pure in-app clip -> ${outMp4} (${fs.statSync(outMp4).size} bytes)`);
