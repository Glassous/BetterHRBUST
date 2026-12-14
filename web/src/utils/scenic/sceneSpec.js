/**
 * 概览风景区域规格与调色板
 *
 * 1:1 移植 `desktop/internal/theme/scenic_spec.go`（对齐 Android DashboardSceneSpec）。
 */

import { hexToColor, lerpColor } from './color.js';
import { skyDarkness, skyDay, skyStars } from './astronomy.js';

export const SEASON = {
  SPRING: 'spring',
  SUMMER: 'summer',
  AUTUMN: 'autumn',
  WINTER: 'winter'
};

const WINTER_SNOW_FESTIVALS = new Set([
  'new_year',
  'chuxi',
  'spring_festival',
  'setsubun',
  'lantern_festival',
  'christmas_eve',
  'christmas'
]);

const FESTIVAL_ACCENTS = {
  new_year: '#254991',
  chuxi: '#A43C47',
  spring_festival: '#C24C36',
  setsubun: '#716891',
  lantern_festival: '#90365D',
  easter: '#A89ADE',
  dragon_boat: '#168C8C',
  mid_autumn: '#424899',
  halloween: '#67297C',
  yi_peng: '#46398A',
  thanksgiving: '#BF6634',
  christmas_eve: '#244475',
  christmas: '#156663'
};

const SEASON_LAND_COLORS = {
  [SEASON.SPRING]: hexToColor('#6EA89C'),
  [SEASON.SUMMER]: hexToColor('#216D67'),
  [SEASON.AUTUMN]: hexToColor('#D9743F'),
  [SEASON.WINTER]: hexToColor('#354568')
};

const SEASON_SKY_DAY = {
  [SEASON.SPRING]: hexToColor('#67B8C9'),
  [SEASON.SUMMER]: hexToColor('#3586C9'),
  [SEASON.AUTUMN]: hexToColor('#8494BA'),
  [SEASON.WINTER]: hexToColor('#739BCA')
};

const SHADE = {
  spring: {
    dawn: hexToColor('#DBA29E'),
    dusk: hexToColor('#BB718A')
  },
  common: {
    night: hexToColor('#35436C'),
    topDawn: hexToColor('#556C92'),
    topDusk: hexToColor('#483E71'),
    topNight: hexToColor('#17243C'),
    horizonDawn: hexToColor('#FFE4BC'),
    horizonDay: hexToColor('#DAF4FF'),
    horizonDusk: hexToColor('#FFBC7C'),
    horizonNight: hexToColor('#8886B0'),
    baseNight: hexToColor('#101C33'),
    darkMix: hexToColor('#101933')
  }
};

/** 判断公历日期是否处于哈尔滨常规冬季降雪月份（11 月至次年 3 月）。 */
export function isWinterSnowMonth(parts) {
  return parts.month >= 11 || parts.month <= 3;
}

/** 判断节日是否属于冬季降雪主题节日。 */
export function isWinterSnowFestival(festivalId) {
  return WINTER_SNOW_FESTIVALS.has(String(festivalId || ''));
}

/** 根据日期与当前节日确定风景画季节。 */
export function sceneSeason(parts, festivalId = '') {
  if (festivalId) {
    if (isWinterSnowFestival(festivalId)) return SEASON.WINTER;
    if (festivalId === 'easter') return SEASON.SPRING;
    if (festivalId === 'dragon_boat') return SEASON.SUMMER;
    return SEASON.AUTUMN;
  }
  if (isWinterSnowMonth(parts)) return SEASON.WINTER;
  if (parts.month <= 5) return SEASON.SPRING;
  if (parts.month <= 8) return SEASON.SUMMER;
  return SEASON.AUTUMN;
}

/** 四季对应的地貌植被基准色。 */
export function seasonLandColor(season) {
  return SEASON_LAND_COLORS[season] || SEASON_LAND_COLORS[SEASON.WINTER];
}

/** 季节或节日对应的氛围强调色（覆盖全部 13 个节日）。 */
export function sceneAccent(season, festivalId = '') {
  const hex = FESTIVAL_ACCENTS[festivalId];
  return hex ? hexToColor(hex) : seasonLandColor(season);
}

/** 根据日期、天文观测、节日与运行设置构造风景画规格。 */
export function buildDashboardSceneSpec({
  parts,
  sky,
  festivalId = '',
  isDark = false,
  motionEnabled = true
}) {
  const season = sceneSeason(parts, festivalId);
  return {
    season,
    sky,
    festivalId,
    vacationTheme: '',
    dailySeed: Math.floor(Date.UTC(parts.year, parts.month - 1, parts.day) / 86400000),
    isDark,
    snowEnabled: season === SEASON.WINTER,
    motionEnabled
  };
}

/** 在无节日覆盖时应用寒暑假专属季节与滑雪/冲浪主题。 */
export function applyVacation(spec, vacation) {
  if (spec.festivalId || !vacation) return spec;
  const next = { ...spec, vacationTheme: vacation };
  if (vacation === 'winter') {
    next.season = SEASON.WINTER;
    next.snowEnabled = true;
  } else if (vacation === 'summer') {
    next.season = SEASON.SUMMER;
    next.snowEnabled = false;
  }
  return next;
}

/**
 * 计算天空、远山、地平线、基色、植被与星空调色板。
 * @returns {{sky: object, middle: object, horizon: object, base: object, leaves: object, stars: number, accent: object}}
 */
export function computeSceneColors(spec) {
  const leaf = seasonLandColor(spec.season);
  const skyDayColor = SEASON_SKY_DAY[spec.season] || SEASON_SKY_DAY[SEASON.WINTER];
  const tint = sceneAccent(spec.season, spec.festivalId);
  const stars = skyStars(spec.sky);
  const day = skyDay(spec.sky);
  const darkness = skyDarkness(spec.sky);

  const shade = (dawn, dayColor, dusk, night) => {
    const twilight = spec.sky.morning ? dawn : dusk;
    const blueHour = lerpColor(night, twilight, 1 - stars);
    const natural = lerpColor(blueHour, dayColor, day);
    const themed = spec.festivalId
      ? lerpColor(natural, tint, 0.21 + 0.11 * darkness)
      : natural;
    return spec.isDark ? lerpColor(themed, SHADE.common.darkMix, 0.2) : themed;
  };

  const middle = shade(
    SHADE.spring.dawn,
    skyDayColor,
    SHADE.spring.dusk,
    SHADE.common.night
  );
  const top = shade(
    SHADE.common.topDawn,
    lerpColor(skyDayColor, hexToColor('#132D52'), 0.5),
    SHADE.common.topDusk,
    SHADE.common.topNight
  );
  const horizon = shade(
    SHADE.common.horizonDawn,
    SHADE.common.horizonDay,
    SHADE.common.horizonDusk,
    SHADE.common.horizonNight
  );

  const baseMix = spec.festivalId ? tint : leaf;
  const base = lerpColor(SHADE.common.baseNight, baseMix, 0.13);
  const leaves = lerpColor(leaf, middle, darkness * 0.48);

  return { sky: top, middle, horizon, base, leaves, stars, accent: tint };
}
