import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.resolve(__dirname, '../public/screenshots');
fs.mkdirSync(outDir, { recursive: true });

const PKG = 'com.glassous.betterhrbust.debug.widgetpreview';
const TEST_RUNNER = `${PKG}.test/androidx.test.runner.AndroidJUnitRunner`;
const ACTIVITY = `${PKG}/com.glassous.betterhrbust.MainActivity`;

const adb = (...args) => execFileSync('adb', args, { encoding: 'utf8' });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function launchTab(tab, extraArgs = []) {
  adb(
    'shell', 'am', 'start', '-W',
    '-n', ACTIVITY,
    '--ei', 'com.glassous.betterhrbust.extra.OPEN_TAB', String(tab),
    ...extraArgs
  );
}

function capture(filename) {
  adb('shell', 'screencap', '-p', '/sdcard/s.png');
  adb('pull', '/sdcard/s.png', path.join(outDir, filename));
  console.log(`Captured ${filename}`);
}

async function captureTheme(mode) {
  const method = mode === 'dark' ? 'seedLandingDark' : 'seedLandingLight';
  adb('shell', 'am', 'instrument', '-w', '-e', 'class', `com.glassous.betterhrbust.NativePreviewTest#${method}`, TEST_RUNNER);

  // 1. 概览（等待系统启动过渡动画完全结束）
  launchTab(0);
  await sleep(2800);
  capture(`android-dashboard-${mode}.png`);

  // 2. 课表
  launchTab(1);
  await sleep(1200);
  capture(`android-timetable-${mode}.png`);
  fs.copyFileSync(
    path.join(outDir, `android-timetable-${mode}.png`),
    path.join(outDir, `android-${mode}.png`)
  );

  // 3. 成绩
  launchTab(2, ['--ei', 'com.glassous.betterhrbust.extra.PREVIEW_SUB_TAB', '0']);
  await sleep(1200);
  capture(`android-scores-${mode}.png`);

  // 4. 考试
  launchTab(2, ['--ei', 'com.glassous.betterhrbust.extra.PREVIEW_SUB_TAB', '1']);
  await sleep(1200);
  capture(`android-exams-${mode}.png`);

  // 5. AI 教务助手（自动加载预置历史对话）
  launchTab(0, ['--ez', 'com.glassous.betterhrbust.extra.PREVIEW_OPEN_AI', 'true']);
  await sleep(1600);
  capture(`android-ai-${mode}.png`);

  // 6. 教学公告页
  launchTab(0, ['--ez', 'com.glassous.betterhrbust.extra.PREVIEW_OPEN_NOTICES', 'true']);
  await sleep(2200);
  capture(`android-notices-${mode}.png`);
}

async function main() {
  await captureTheme('light');
  await captureTheme('dark');
  adb('shell', 'am', 'force-stop', PKG);
  console.log('All Android screenshots captured!');
}

main().catch((err) => {
  console.error(err);
  process.exitCode = 1;
});
