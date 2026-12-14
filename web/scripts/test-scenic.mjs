import assert from 'node:assert/strict';
import {
  harbinCelestialAt,
  harbinDailyEvents,
  harbinParts
} from '../src/utils/scenic/astronomy.js';
import {
  SEASON,
  buildDashboardSceneSpec,
  computeSceneColors,
  sceneSeason
} from '../src/utils/scenic/sceneSpec.js';

// 季节：节日优先与月份兜底
assert.equal(sceneSeason({ year: 2026, month: 12, day: 25 }, 'christmas'), SEASON.WINTER);
assert.equal(sceneSeason({ year: 2026, month: 4, day: 5 }, 'easter'), SEASON.SPRING);
assert.equal(sceneSeason({ year: 2026, month: 6, day: 19 }, 'dragon_boat'), SEASON.SUMMER);
assert.equal(sceneSeason({ year: 2026, month: 9, day: 25 }, 'mid_autumn'), SEASON.AUTUMN);
assert.equal(sceneSeason({ year: 2026, month: 7, day: 8 }, ''), SEASON.SUMMER);
assert.equal(sceneSeason({ year: 2026, month: 11, day: 20 }, ''), SEASON.WINTER);
assert.equal(sceneSeason({ year: 2026, month: 4, day: 20 }, ''), SEASON.SPRING);
assert.equal(sceneSeason({ year: 2026, month: 10, day: 20 }, ''), SEASON.AUTUMN);

// 天文：正午太阳在地平线上、午夜在地平线下
const noon = new Date('2026-12-14T12:00:00+08:00');
const midnight = new Date('2026-12-14T00:30:00+08:00');
const noonSky = harbinCelestialAt(noon);
const midnightSky = harbinCelestialAt(midnight);
assert.ok(noonSky.sun.altitude > 0, `expected noon sun above horizon, got ${noonSky.sun.altitude}`);
assert.ok(midnightSky.sun.altitude < -12, `expected midnight sun below horizon, got ${midnightSky.sun.altitude}`);
assert.ok(noonSky.fraction >= 0 && noonSky.fraction <= 1);
assert.ok(Number.isFinite(noonSky.limbAngle));
assert.ok(noonSky.solarX >= 0.48 && noonSky.solarX <= 0.86);
assert.equal(harbinParts(noon).hour, 12);
assert.equal(harbinParts(noon).day, 14);

// 日出应早于日落
const parts = harbinParts(noon);
const events = harbinDailyEvents(parts);
assert.ok(events.sunrise.getTime() < events.noon.getTime());
assert.ok(events.noon.getTime() < events.sunset.getTime());

// 调色板：四季输出合法颜色，冬夏基色不同
const winterSpec = buildDashboardSceneSpec({
  parts,
  sky: noonSky,
  festivalId: '',
  isDark: false,
  motionEnabled: true
});
const winterColors = computeSceneColors(winterSpec);
assert.equal(winterSpec.season, SEASON.WINTER);
assert.equal(winterSpec.snowEnabled, true);
assert.equal(winterColors.stars, 0);

const summerParts = { year: 2026, month: 7, day: 8 };
const summerSpec = buildDashboardSceneSpec({
  parts: summerParts,
  sky: noonSky,
  festivalId: '',
  isDark: false,
  motionEnabled: true
});
const summerColors = computeSceneColors(summerSpec);
assert.equal(summerSpec.season, SEASON.SUMMER);
assert.notDeepEqual(winterColors.base, summerColors.base);

for (const color of [winterColors.sky, winterColors.middle, winterColors.horizon, winterColors.base, winterColors.leaves, winterColors.accent]) {
  for (const channel of ['r', 'g', 'b', 'a']) {
    assert.ok(Number.isFinite(color[channel]) && color[channel] >= 0 && color[channel] <= 255);
  }
}

console.log('test-scenic.mjs passed');
