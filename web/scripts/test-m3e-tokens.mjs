/**
 * M3E 设计系统守卫测试
 *
 * 1. 规范令牌必须齐备（颜色角色、字阶、形状、高度、状态、动效、弹簧）
 * 2. 源码里引用的 --md-sys-* / --app-* 变量必须都有定义（防拼写漂移）
 * 3. 旧 MD3 令牌与 .md-btn/.md-state/.md-icon-btn/.md-chip 不得回流
 * 4. 不得引入任何 MD3 / 图标依赖
 * 5. 图标系统保持原样（Icon.vue 字形与描边宽度不变）
 */
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, extname, dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, '..');
const SRC = join(ROOT, 'src');
const STYLES = join(SRC, 'styles', 'm3e');

let failures = 0;
let checks = 0;

function ok(label) {
  checks += 1;
  console.log(`  ✓ ${label}`);
}

function fail(label, detail) {
  checks += 1;
  failures += 1;
  console.error(`  ✗ ${label}${detail ? `\n      ${detail}` : ''}`);
}

function read(file) {
  return readFileSync(file, 'utf8');
}

function walk(dir, out = []) {
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry);
    const st = statSync(full);
    if (st.isDirectory()) walk(full, out);
    else if (['.vue', '.js', '.mjs', '.css'].includes(extname(entry))) out.push(full);
  }
  return out;
}

// ---------------------------------------------------------------- 1. 令牌齐备
console.log('\n[m3e] 规范令牌');
const tokenFiles = readdirSync(STYLES).filter(name => name.endsWith('.css'));
const tokenText = tokenFiles.map(name => read(join(STYLES, name))).join('\n');
const defined = new Set([...tokenText.matchAll(/(--[a-zA-Z0-9-]+)\s*:/g)].map(m => m[1]));

const REQUIRED = {
  '颜色': [
    '--md-sys-color-primary',
    '--md-sys-color-on-primary',
    '--md-sys-color-primary-container',
    '--md-sys-color-secondary-container',
    '--md-sys-color-tertiary-container',
    '--md-sys-color-error',
    '--md-sys-color-surface',
    '--md-sys-color-on-surface',
    '--md-sys-color-on-surface-variant',
    '--md-sys-color-surface-container-lowest',
    '--md-sys-color-surface-container-highest',
    '--md-sys-color-outline',
    '--md-sys-color-outline-variant',
    '--md-sys-color-inverse-surface',
    '--md-sys-color-inverse-on-surface',
    '--md-sys-color-scrim',
    '--md-sys-color-surface-tint',
    '--md-sys-color-shadow'
  ],
  '字阶': [
    '--md-sys-typescale-display-large-size',
    '--md-sys-typescale-headline-small-size',
    '--md-sys-typescale-title-large-size',
    '--md-sys-typescale-title-medium-size',
    '--md-sys-typescale-body-large-size',
    '--md-sys-typescale-body-small-size',
    '--md-sys-typescale-label-large-size',
    '--md-sys-typescale-label-small-size',
    '--md-sys-typescale-display-small-emphasized-weight',
    '--md-sys-typescale-title-medium-emphasized-weight',
    '--md-sys-typescale-label-large-emphasized-weight'
  ],
  '形状': [
    '--md-sys-shape-corner-none',
    '--md-sys-shape-corner-extra-small',
    '--md-sys-shape-corner-small',
    '--md-sys-shape-corner-medium',
    '--md-sys-shape-corner-large',
    '--md-sys-shape-corner-large-increased',
    '--md-sys-shape-corner-extra-large',
    '--md-sys-shape-corner-extra-large-increased',
    '--md-sys-shape-corner-extra-extra-large',
    '--md-sys-shape-corner-full'
  ],
  '高度': [
    '--md-sys-elevation-level0',
    '--md-sys-elevation-level1',
    '--md-sys-elevation-level2',
    '--md-sys-elevation-level3',
    '--md-sys-elevation-level4',
    '--md-sys-elevation-level5'
  ],
  '状态层': [
    '--md-sys-state-hover-opacity',
    '--md-sys-state-focus-opacity',
    '--md-sys-state-pressed-opacity',
    '--md-sys-state-dragged-opacity',
    '--md-sys-state-disabled-content-opacity',
    '--md-sys-state-disabled-container-opacity'
  ],
  '动效': [
    '--md-sys-motion-duration-short4',
    '--md-sys-motion-duration-long2',
    '--md-sys-motion-easing-emphasized',
    '--md-sys-motion-easing-emphasized-accelerate',
    '--md-sys-motion-easing-emphasized-decelerate',
    '--md-sys-motion-easing-standard',
    '--md-sys-motion-easing-linear',
    '--md-sys-motion-spring-spatial-default',
    '--md-sys-motion-spring-spatial-fast',
    '--md-sys-motion-spring-spatial-slow',
    '--md-sys-motion-spring-effects-default',
    '--md-sys-motion-spring-effects-fast',
    '--md-sys-motion-spring-effects-slow'
  ]
};

for (const [group, names] of Object.entries(REQUIRED)) {
  const missing = names.filter(name => !defined.has(name));
  if (missing.length) fail(`${group}令牌缺失`, missing.join(', '));
  else ok(`${group}令牌齐备（${names.length} 项）`);
}

// 深色主题必须重定义全部颜色角色
const colorText = read(join(STYLES, 'tokens-color.css'));
const darkBlock = colorText.slice(colorText.indexOf('.dark {'));
const darkMissing = REQUIRED['颜色'].filter(name => !new RegExp(`${name}\\s*:`).test(darkBlock));
if (darkMissing.length) fail('深色主题缺少颜色角色', darkMissing.join(', '));
else ok('深色主题重定义全部颜色角色');

// ------------------------------------------------- 2. 引用必须有定义
console.log('\n[m3e] 令牌引用完整性');
const RUNTIME_VARS = new Set([
  '--course-h',
  '--stage-h',
  '--m3-wave-amp',
  '--radar-accent',
  '--radar-shape',
  '--radar-countdown-text',
  '--tail-x',
  '--tail-height',
  '--rise'
]);
const files = [...walk(SRC), join(ROOT, 'index.html')];
const undefinedRefs = new Map();

for (const file of files) {
  const text = read(file);
  for (const match of text.matchAll(/var\(\s*(--[a-zA-Z0-9-]+)/g)) {
    const name = match[1];
    // 模板字符串拼接出的动态变量名（如 var(--md-sys-color-${tone})）跳过
    if (name.endsWith('-')) continue;
    if (RUNTIME_VARS.has(name)) continue;
    if (defined.has(name)) continue;
    if (!undefinedRefs.has(name)) undefinedRefs.set(name, file.replace(ROOT, '').replace(/\\/g, '/'));
  }
}

if (undefinedRefs.size) {
  fail('存在未定义的 CSS 变量引用', [...undefinedRefs].map(([n, f]) => `${n}（${f}）`).join('\n      '));
} else {
  ok(`全部 var(--…) 引用均有定义（扫描 ${files.length} 个文件）`);
}

// ------------------------------------------------- 3. 旧令牌不得回流
console.log('\n[m3e] 旧 MD3 层移除');
const LEGACY_PATTERNS = [
  'var(--ink-',
  'var(--bg-',
  'var(--accent',
  'var(--radius-',
  'var(--sem-',
  'var(--border-',
  'var(--shape-',
  'var(--ease-',
  'var(--duration-',
  'var(--shadow-float'
];
const legacyHits = [];
for (const file of files) {
  const text = read(file);
  for (const pattern of LEGACY_PATTERNS) {
    if (text.includes(pattern)) legacyHits.push(`${file.replace(ROOT, '').replace(/\\/g, '/')} → ${pattern}`);
  }
}
if (legacyHits.length) fail('旧令牌仍被引用', legacyHits.join('\n      '));
else ok('旧 --ink/--bg/--accent/--radius/--sem/--border/--shape/--ease/--duration 已清零');

const mainCss = read(join(SRC, 'assets', 'main.css'));
const deadClasses = ['.md-btn', '.md-state', '.md-icon-btn', '.md-chip'].filter(cls => mainCss.includes(cls));
if (deadClasses.length) fail('main.css 仍残留旧组件类', deadClasses.join(', '));
else ok('main.css 已移除 .md-btn/.md-state/.md-icon-btn/.md-chip');

// ------------------------------------------------- 4. 不得引入 MD3 / 图标依赖
console.log('\n[m3e] 依赖约束');
const pkg = JSON.parse(read(join(ROOT, 'package.json')));
const deps = { ...pkg.dependencies, ...pkg.devDependencies };
const forbidden = Object.keys(deps).filter(name => (
  name.startsWith('@material/')
  || name.startsWith('@mui/')
  || name === 'material-symbols'
  || name === 'mdui'
  || name.startsWith('material-icons')
));
if (forbidden.length) fail('引入了 MD3 / 图标依赖', forbidden.join(', '));
else ok('未引入任何 MD3 / 图标依赖');

// ------------------------------------------------- 5. 图标系统保持原样
console.log('\n[m3e] 图标系统');
const iconText = read(join(SRC, 'components', 'icons', 'Icon.vue'));
const ICON_NAMES = [
  'dashboard', 'timetable', 'score', 'exam', 'program', 'process', 'classroom', 'profile',
  'notice', 'course', 'evaluation', 'resources', 'external-link', 'file-text', 'terminal',
  'settings', 'sun', 'moon', 'chevron-left', 'chevron-right', 'chevron-down', 'chevron-up',
  'search', 'filter', 'download', 'refresh', 'eye', 'eye-off', 'check', 'star', 'star-filled',
  'x', 'clock', 'calendar', 'map-pin', 'sparkles', 'alert', 'message', 'send', 'inbox', 'trash',
  'ban', 'logout', 'plus', 'edit', 'swap', 'flask', 'lock', 'key', 'mail', 'shield', 'users',
  'check-circle', 'alert-triangle', 'warning', 'github', 'collapse', 'expand'
];

if (iconText.includes('stroke-width="1.95"')) ok('Icon.vue 描边宽度仍为 1.95');
else fail('Icon.vue 描边宽度被改动');

if (iconText.includes('customClass')) ok('Icon.vue 仍暴露 customClass prop');
else fail('Icon.vue 的 customClass prop 被改动');

const missingGlyphs = ICON_NAMES.filter(name => !iconText.includes(`'${name}'`));
if (missingGlyphs.length) fail('Icon.vue 字形缺失', missingGlyphs.join(', '));
else ok(`Icon.vue ${ICON_NAMES.length} 个字形完整保留`);

if (/<img|@material|material-symbols/.test(iconText)) fail('Icon.vue 混入了非 SVG 图标来源');
else ok('Icon.vue 仍为纯 SVG 实现');

// ---------------------------------------------------------------- 汇总
console.log('');
if (failures) {
  console.error(`M3E 守卫失败：${failures}/${checks} 项未通过`);
  process.exit(1);
}
console.log(`M3E 守卫全部通过：${checks} 项`);
