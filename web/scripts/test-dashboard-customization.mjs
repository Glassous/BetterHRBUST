import assert from 'node:assert/strict';
import {
  DASHBOARD_CARD_IDS,
  DASHBOARD_HEADER_IDS,
  DASHBOARD_MAX_EXTRA,
  DASHBOARD_STORAGE_KEYS,
  clampExtraHeight,
  computeAutoScrollVelocity,
  isExtraOutOfBounds,
  isHeaderVisible,
  maxExtraForViewport,
  moveByKey,
  moveToEnd,
  moveToVisibleIndex,
  parseCardOrder,
  parseHeaderExtra,
  parseHiddenItems,
  parseLayoutSnapshot,
  removedLibraryItems,
  roughlyEqual,
  serializeCardOrder,
  serializeHeaderExtra,
  serializeHiddenItems,
  withRubberBand
} from '../src/utils/dashboardCustomization.js';
import {
  contrastRatio,
  deriveMonetPalette,
  extractSeedColorFromPixels,
  hexToRgb,
  normalizeHex,
  paletteToCssVars,
  rgbToHsl
} from '../src/utils/coverColor.js';
import {
  DEFAULT_COVER_CROP,
  COVER_KINDS,
  COVER_LIMITS,
  COVER_PLAYBACK,
  coverFrameRect,
  coverImageStyle,
  deriveCourseBaseColor,
  detectCoverKind,
  normalizeCoverPlayback,
  validateCoverMediaFile,
  normalizeCoverCrop,
  panCoverCrop,
  parseCoverCrop,
  sampleCourseBaseFromPixels,
  serializeCoverCrop,
  zoomCoverCrop
} from '../src/utils/dashboardCover.js';

function hexToRgbArray(hex) {
  const rgb = hexToRgb(hex);
  return [rgb.r, rgb.g, rgb.b];
}

function makePixels(colors, repeat = 4) {
  const out = [];
  for (const [hex, count = repeat] of colors) {
    const [r, g, b] = hexToRgbArray(hex);
    for (let i = 0; i < count; i += 1) out.push(r, g, b, 255);
  }
  return new Uint8ClampedArray(out);
}

// 1. 默认顺序与解析
assert.deepEqual(parseCardOrder(null), [...DASHBOARD_CARD_IDS]);
assert.deepEqual(parseCardOrder(''), [...DASHBOARD_CARD_IDS]);
assert.deepEqual(parseCardOrder('   '), [...DASHBOARD_CARD_IDS]);
assert.deepEqual(parseCardOrder('not-json'), [...DASHBOARD_CARD_IDS]);

// 保留合法顺序、去重、忽略未知 key、补齐缺失卡片
{
  const parsed = parseCardOrder('notice, unknown, gpa, notice, classroom');
  assert.equal(parsed.length, DASHBOARD_CARD_IDS.length);
  assert.deepEqual(parsed.slice(0, 3), ['notice', 'gpa', 'classroom']);
  assert.equal(new Set(parsed).size, DASHBOARD_CARD_IDS.length);
  assert.deepEqual([...parsed].sort(), [...DASHBOARD_CARD_IDS].sort());
}

// 序列化与解析 round-trip
{
  const reversed = [...DASHBOARD_CARD_IDS].reverse();
  assert.deepEqual(parseCardOrder(serializeCardOrder(reversed)), reversed);
  assert.equal(serializeCardOrder(['gpa', 'gpa', 'unknown', 'exam']), 'gpa,exam');
}

// JSON 数组形式也能解析
assert.deepEqual(parseCardOrder('["exam","gpa"]').slice(0, 2), ['exam', 'gpa']);

// 2. 移动 / 追加 / 可见索引插入
{
  const initial = ['gpa', 'semester', 'exam', 'program'];
  assert.deepEqual(moveByKey(initial, 'gpa', 'exam'), ['semester', 'exam', 'gpa', 'program']);
  assert.equal(moveByKey(initial, 'missing', 'gpa'), initial);
  assert.equal(moveByKey(initial, 'gpa', 'gpa'), initial);

  assert.deepEqual(moveToEnd(initial, 'gpa'), ['semester', 'exam', 'program', 'gpa']);
  assert.deepEqual(moveToEnd(initial, 'program'), ['gpa', 'semester', 'exam', 'program']);

  const visibleWithout = ['semester', 'exam', 'program'];
  assert.deepEqual(
    moveToVisibleIndex(initial, 'gpa', visibleWithout, 0),
    ['gpa', 'semester', 'exam', 'program']
  );
  assert.deepEqual(
    moveToVisibleIndex(initial, 'gpa', visibleWithout, 1),
    ['semester', 'gpa', 'exam', 'program']
  );
  assert.deepEqual(
    moveToVisibleIndex(initial, 'gpa', visibleWithout, 3),
    ['semester', 'exam', 'program', 'gpa']
  );
  assert.deepEqual(
    moveToVisibleIndex(initial, 'gpa', [], 0),
    ['gpa', 'semester', 'exam', 'program']
  );
  // 隐藏卡片保留相对位置
  const withHidden = ['gpa', 'semester', 'exam', 'program'];
  assert.deepEqual(
    moveToVisibleIndex(withHidden, 'gpa', ['exam', 'program'], 1),
    ['semester', 'exam', 'gpa', 'program']
  );
}

// 3. 已移除项解析 / 序列化 / 组件库顺序
{
  assert.equal(parseHiddenItems(null).size, 0);
  assert.equal(parseHiddenItems('   ').size, 0);
  const parsed = parseHiddenItems('greeting, unknown, gpa, courses, gpa');
  assert.deepEqual([...parsed].sort(), ['courses', 'gpa', 'greeting'].sort());
  assert.equal(serializeHiddenItems(parsed), 'greeting,courses,gpa');
  assert.deepEqual(parseHiddenItems(serializeHiddenItems(parsed)), parsed);
  assert.equal(isHeaderVisible(parsed, 'greeting'), false);
  assert.equal(isHeaderVisible(parseHiddenItems('gpa'), 'greeting'), true);

  const library = removedLibraryItems(parsed);
  assert.deepEqual(
    library.map(item => `${item.type}:${item.id}`),
    ['header:greeting', 'header:courses', 'card:gpa']
  );
  assert.deepEqual(removedLibraryItems(new Set()), []);
  assert.deepEqual(DASHBOARD_HEADER_IDS, ['greeting', 'courses']);
}

// 4. 顶部额外高度
{
  assert.equal(parseHeaderExtra(null), 0);
  assert.equal(parseHeaderExtra('abc'), 0);
  assert.equal(parseHeaderExtra('-20'), 0);
  assert.equal(parseHeaderExtra('500'), DASHBOARD_MAX_EXTRA);
  assert.equal(parseHeaderExtra('42'), 42);
  assert.equal(clampExtraHeight(-20), 0);
  assert.equal(clampExtraHeight(500), DASHBOARD_MAX_EXTRA);
  assert.equal(clampExtraHeight(42), 42);
  assert.equal(clampExtraHeight(200, 60), 60);
  assert.equal(serializeHeaderExtra(42.04), '42');
  assert.equal(serializeHeaderExtra(999), String(DASHBOARD_MAX_EXTRA));

  const smallCap = maxExtraForViewport(600);
  assert.ok(smallCap >= 48 && smallCap <= DASHBOARD_MAX_EXTRA);
  assert.equal(maxExtraForViewport(1000), DASHBOARD_MAX_EXTRA);
  assert.equal(maxExtraForViewport(0), DASHBOARD_MAX_EXTRA);

  const overMax = withRubberBand(200, DASHBOARD_MAX_EXTRA, 18);
  assert.ok(overMax > DASHBOARD_MAX_EXTRA && overMax < DASHBOARD_MAX_EXTRA + 18);
  const underMin = withRubberBand(-100, DASHBOARD_MAX_EXTRA, 18);
  assert.ok(underMin < 0 && underMin > -18);

  assert.equal(isExtraOutOfBounds(50, DASHBOARD_MAX_EXTRA), false);
  assert.equal(isExtraOutOfBounds(-2, DASHBOARD_MAX_EXTRA), true);
  assert.equal(isExtraOutOfBounds(115, DASHBOARD_MAX_EXTRA), true);
  assert.equal(roughlyEqual(10, 10.1), true);
  assert.equal(roughlyEqual(10, 11), false);
}

// 5. 布局快照安全回退
{
  const fallback = parseLayoutSnapshot({ order: null, hidden: null, extra: 'bad', maxExtra: 80 });
  assert.deepEqual(fallback.order, [...DASHBOARD_CARD_IDS]);
  assert.equal(fallback.hidden.size, 0);
  assert.equal(fallback.extra, 0);

  const snapshot = parseLayoutSnapshot({
    order: 'exam,gpa',
    hidden: 'greeting,notice',
    extra: '120',
    maxExtra: 90
  });
  assert.deepEqual(snapshot.order.slice(0, 2), ['exam', 'gpa']);
  assert.equal(snapshot.order.length, DASHBOARD_CARD_IDS.length);
  assert.deepEqual([...snapshot.hidden].sort(), ['greeting', 'notice']);
  assert.equal(snapshot.extra, 90);
  assert.equal(DASHBOARD_STORAGE_KEYS.order, 'better_hrbust_dashboard_card_order');
  assert.ok(Object.values(DASHBOARD_STORAGE_KEYS).every(key => key.startsWith('better_hrbust_dashboard_')));
}

// 6. 自动滚动连续速度函数
{
  const base = { top: 64, bottom: 800, edge: 96, bottomInset: 0, maxSpeed: 28 };
  assert.equal(computeAutoScrollVelocity({ ...base, y: 400 }), 0);
  assert.ok(computeAutoScrollVelocity({ ...base, y: 64 }) < 0);
  assert.ok(computeAutoScrollVelocity({ ...base, y: 10 }) < computeAutoScrollVelocity({ ...base, y: 64 }));
  assert.ok(computeAutoScrollVelocity({ ...base, y: 790 }) > 0);
  assert.ok(computeAutoScrollVelocity({ ...base, y: 800 }) > computeAutoScrollVelocity({ ...base, y: 720 }));

  // 触发边界连续从 0 开始
  const nearBottom = computeAutoScrollVelocity({ ...base, y: base.bottom - base.edge + 0.01 });
  assert.ok(nearBottom > 0 && nearBottom < 0.01);
  const nearTop = computeAutoScrollVelocity({ ...base, y: base.top + base.edge - 0.01 });
  assert.ok(nearTop < 0 && nearTop > -0.01);

  // 单调性：越靠近底部越快
  let prev = -Infinity;
  for (let y = 700; y <= 800; y += 10) {
    const speed = computeAutoScrollVelocity({ ...base, y });
    assert.ok(speed >= prev, `speed should be monotonic at y=${y}`);
    prev = speed;
  }

  // 组件库区域（bottomInset）仍能触发并加速滚动
  const overSheet = computeAutoScrollVelocity({ ...base, y: 760, bottomInset: 64 });
  const withoutInset = computeAutoScrollVelocity({ ...base, y: 760, bottomInset: 0 });
  assert.ok(overSheet > 0);
  assert.ok(overSheet > withoutInset);

  // 越界/非法输入
  assert.equal(computeAutoScrollVelocity({ y: 100, top: 100, bottom: 100 }), 0);
  assert.equal(computeAutoScrollVelocity({ y: NaN, top: 0, bottom: 100 }), 0);
  assert.equal(computeAutoScrollVelocity({ y: 50, top: 0, bottom: 100, maxSpeed: 0 }), 0);
}

// 7. 封面裁切
{
  assert.deepEqual(normalizeCoverCrop(null), DEFAULT_COVER_CROP);
  assert.deepEqual(parseCoverCrop('{bad json'), DEFAULT_COVER_CROP);
  const crop = normalizeCoverCrop({ x: 2, y: -1, zoom: 99 });
  assert.equal(crop.x, 1);
  assert.equal(crop.y, 0);
  assert.equal(crop.zoom, 4);

  const roundTrip = parseCoverCrop(serializeCoverCrop({ x: 0.25, y: 0.75, zoom: 2.5 }));
  assert.ok(Math.abs(roundTrip.x - 0.25) < 0.002);
  assert.ok(Math.abs(roundTrip.y - 0.75) < 0.002);
  assert.ok(Math.abs(roundTrip.zoom - 2.5) < 0.002);

  const panned = panCoverCrop({ x: 0.5, y: 0.5, zoom: 1 }, 100, -50, 200, 100);
  assert.ok(Math.abs(panned.x - 0) < 1e-9);
  assert.ok(Math.abs(panned.y - 1) < 1e-9);

  const zoomed = zoomCoverCrop({ x: 0.3, y: 0.4, zoom: 2 }, 10);
  assert.equal(zoomed.zoom, 4);
  assert.equal(zoomed.x, 0.3);
  assert.equal(zoomed.y, 0.4);
  assert.equal(zoomCoverCrop({ x: 0.5, y: 0.5, zoom: 1 }, 0.01).zoom, 1);

  const style = coverImageStyle({ x: 0.25, y: 0.75, zoom: 2 });
  assert.equal(style.objectPosition, '25.00% 75.00%');
  assert.equal(style.transform, 'scale(2.0000)');
  assert.equal(style.transformOrigin, '25.00% 75.00%');
}

// 8. 主色提取与莫奈色板
{
  const redPixels = makePixels([
    ['#ffffff', 20],
    ['#101010', 10],
    ['#e53935', 30]
  ]);
  const seed = extractSeedColorFromPixels(redPixels);
  assert.ok(normalizeHex(seed));
  const seedHsl = rgbToHsl(...Object.values(hexToRgb(seed)));
  assert.ok(seedHsl.h < 30 || seedHsl.h > 330, `expected reddish seed, got ${seed} h=${seedHsl.h}`);

  assert.equal(extractSeedColorFromPixels(new Uint8ClampedArray(0), '#123456'), '#123456');
  assert.equal(extractSeedColorFromPixels(new Uint8ClampedArray(0)), '#6366f1');

  const bluePixels = makePixels([
    ['#ffffff', 10],
    ['#1976d2', 40],
    ['#0d47a1', 10]
  ]);
  const blueSeed = extractSeedColorFromPixels(bluePixels);
  const blueHsl = rgbToHsl(...Object.values(hexToRgb(blueSeed)));
  assert.ok(blueHsl.h > 190 && blueHsl.h < 240, `expected blue seed, got ${blueSeed} h=${blueHsl.h}`);

  for (const dark of [false, true]) {
    const palette = deriveMonetPalette('#e53935', dark);
    for (const [bgKey, fgKey] of [
      ['primary', 'onPrimary'],
      ['primaryContainer', 'onPrimaryContainer'],
      ['secondary', 'onSecondary'],
      ['secondaryContainer', 'onSecondaryContainer'],
      ['tertiary', 'onTertiary'],
      ['tertiaryContainer', 'onTertiaryContainer']
    ]) {
      const ratio = contrastRatio(palette[bgKey], palette[fgKey]);
      assert.ok(ratio >= 4.5, `${dark ? 'dark' : 'light'} ${bgKey}/${fgKey} contrast ${ratio.toFixed(2)} < 4.5`);
    }
    assert.ok(normalizeHex(palette.primary));
    const vars = paletteToCssVars(palette);
    assert.ok(vars['--md-sys-color-primary']);
    assert.ok(vars['--md-sys-color-on-primary']);
    assert.ok(vars['--md-sys-color-primary-container']);
    assert.ok(vars['--md-sys-color-on-primary-container']);
  }

  // 不同种子得到不同主色
  const red = deriveMonetPalette('#e53935', false);
  const green = deriveMonetPalette('#2e7d32', false);
  assert.notEqual(red.primary, green.primary);
}

console.log('test-dashboard-customization.mjs passed');

/* course glass color derivation matches Android courseBackground/CourseGlass */
{
  const bright = deriveCourseBaseColor(1, 1, 1);
  assert.ok(bright.tint.a === 0.68, 'course glass alpha should be 0.68');
  assert.ok(Math.abs(bright.base.r - 0.30) < 1e-6, `bright base should be darkened to 0.30 by luminance gain, got ${bright.base.r}`);
  const dark = deriveCourseBaseColor(0.05, 0.1, 0.2);
  assert.ok(dark.base.r > 0 && Math.abs(dark.base.r - 0.86 * 0.05) < 1e-6, 'dark base should follow average*gain');
  assert.equal(Math.round(dark.tint.r * 255), Math.round(dark.base.r * 0.72 * 255));
  const rect = coverFrameRect(100, 50, 200, 200, { x: 0.5, y: 0.5, zoom: 2 });
  assert.ok(Math.abs(rect.w - 800) < 1e-6 && Math.abs(rect.h - 400) < 1e-6, 'cover frame rect should scale with zoom');
  const pixels = new Uint8ClampedArray(4 * 4 * 4).fill(128);
  const sampled = sampleCourseBaseFromPixels(pixels, 4, 4, 80, 120, { x: 0.5, y: 0.5, zoom: 1 });
  assert.ok(sampled.tintCss.startsWith('rgba('), 'sampled tint css should be rgba');
  assert.ok(/,\s*0\.68\)$/.test(sampled.tintCss), 'sampled tint css should keep 0.68 alpha');
}


/* animated / video cover helpers */
{
  assert.equal(detectCoverKind('image/gif', 'a.bin'), COVER_KINDS.ANIMATED);
  assert.equal(detectCoverKind('image/webp', 'a'), COVER_KINDS.ANIMATED);
  assert.equal(detectCoverKind('video/mp4', 'a'), COVER_KINDS.VIDEO);
  assert.equal(detectCoverKind('', 'clip.MOV'), COVER_KINDS.VIDEO);
  assert.equal(detectCoverKind('image/png', 'a.png'), COVER_KINDS.STATIC);
  assert.equal(normalizeCoverPlayback('once'), COVER_PLAYBACK.ONCE);
  assert.equal(normalizeCoverPlayback('bogus'), COVER_PLAYBACK.LOOP);
  assert.equal(validateCoverMediaFile({ size: COVER_LIMITS.animatedBytes + 1 }, COVER_KINDS.ANIMATED), '动图文件不能超过 30MB');
  assert.equal(validateCoverMediaFile({ size: COVER_LIMITS.videoBytes + 1 }, COVER_KINDS.VIDEO), '视频文件不能超过 100MB');
  assert.equal(validateCoverMediaFile({ size: 1234 }, COVER_KINDS.STATIC), '');
}
