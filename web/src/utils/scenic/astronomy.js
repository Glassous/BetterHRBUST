/**
 * 哈尔滨天文观测计算
 *
 * 1:1 移植 `desktop/internal/theme/astronomy.go`：
 * 太阳/月亮高度角、方位角、日出日落、月相亮面比例与明暗界线倾角。
 * 所有“当地时间”固定按 UTC+8 计算，避免浏览器所在时区影响结果。
 */

import { clamp, fade } from './color.js';

export const HARBIN_LAT = 45.75;
export const HARBIN_LON = 126.65;
export const HARBIN_OFFSET_MINUTES = 480;

const HARBIN_OFFSET_MS = HARBIN_OFFSET_MINUTES * 60 * 1000;
const DEG = Math.PI / 180;
const RAD = 180 / Math.PI;
const OBLIQ = 23.4397 * DEG;

const eventsCache = new Map();
const EVENTS_CACHE_LIMIT = 2;

function dayKey(parts) {
  return `${parts.year}-${String(parts.month).padStart(2, '0')}-${String(parts.day).padStart(2, '0')}`;
}

/** 将瞬时时间换算为哈尔滨本地日期/时刻。 */
export function harbinParts(instant = new Date()) {
  const d = new Date(instant.getTime() + HARBIN_OFFSET_MS);
  return {
    year: d.getUTCFullYear(),
    month: d.getUTCMonth() + 1,
    day: d.getUTCDate(),
    hour: d.getUTCHours(),
    minute: d.getUTCMinutes(),
    second: d.getUTCSeconds(),
    weekday: ((d.getUTCDay() + 6) % 7) + 1
  };
}

/** 哈尔滨本地日期 00:00 对应的 UTC 毫秒。 */
function harbinMidnight(parts) {
  return Date.UTC(parts.year, parts.month - 1, parts.day) - HARBIN_OFFSET_MS;
}

function daysSinceJ2000(instant) {
  return instant.getTime() / 86400000 - 10957.5;
}

function sunEquatorial(d) {
  const m = DEG * (357.5291 + 0.98560028 * d);
  const c = DEG * (1.9148 * Math.sin(m) + 0.02 * Math.sin(2 * m) + 0.0003 * Math.sin(3 * m));
  const p = DEG * 102.9372;
  const l = m + c + p + Math.PI;
  return {
    ra: Math.atan2(Math.sin(l) * Math.cos(OBLIQ), Math.cos(l)),
    dec: Math.asin(Math.sin(OBLIQ) * Math.sin(l))
  };
}

function moonEquatorial(d) {
  const l0 = DEG * (218.316 + 13.176396 * d);
  const m = DEG * (134.963 + 13.064993 * d);
  const f = DEG * (93.272 + 13.22935 * d);
  const l = l0 + DEG * 6.289 * Math.sin(m);
  const b = DEG * 5.128 * Math.sin(f);
  const distKm = 385001 - 20905 * Math.cos(m);
  const ra = Math.atan2(
    Math.sin(l) * Math.cos(OBLIQ) - Math.tan(b) * Math.sin(OBLIQ),
    Math.cos(l)
  );
  const dec = Math.asin(
    Math.sin(b) * Math.cos(OBLIQ) + Math.cos(b) * Math.sin(OBLIQ) * Math.sin(l)
  );
  return { ra, dec, distKm };
}

function siderealTime(d, lonRad) {
  return DEG * (280.16 + 360.9856235 * d) + lonRad;
}

function horizontalCoords(h, phi, dec) {
  const altRad = Math.asin(clamp(Math.sin(phi) * Math.sin(dec) + Math.cos(phi) * Math.cos(dec) * Math.cos(h), -1, 1));
  const azFromSouth = Math.atan2(
    Math.sin(h),
    Math.cos(h) * Math.sin(phi) - Math.tan(dec) * Math.cos(phi)
  );
  const azDeg = ((azFromSouth * RAD + 180 + 360) % 360 + 360) % 360;
  return { altRad, azDeg };
}

function astroRefraction(altRad) {
  const alt = altRad < 0 ? 0 : altRad;
  return 0.0002967 / Math.tan(alt + 0.00312536 / (alt + 0.08901179));
}

function sunPositionAt(instant, latDeg, lonDeg) {
  const d = daysSinceJ2000(instant);
  const phi = latDeg * DEG;
  const lon = lonDeg * DEG;
  const { ra, dec } = sunEquatorial(d);
  const h = siderealTime(d, lon) - ra;
  const { altRad, azDeg } = horizontalCoords(h, phi, dec);
  return { altitude: altRad * RAD, azimuth: azDeg };
}

function moonStateAt(instant, latDeg, lonDeg) {
  const d = daysSinceJ2000(instant);
  const phi = latDeg * DEG;
  const lon = lonDeg * DEG;
  const sun = sunEquatorial(d);
  const moon = moonEquatorial(d);

  const h = siderealTime(d, lon) - moon.ra;
  const { altRad: trueAltRad, azDeg } = horizontalCoords(h, phi, moon.dec);

  const localAltRad = Math.atan2(
    Math.sin(trueAltRad) - 6371 / moon.distKm,
    Math.cos(trueAltRad)
  );
  const refractedAlt = localAltRad + astroRefraction(localAltRad);

  const pa = Math.atan2(
    Math.sin(h),
    Math.tan(phi) * Math.cos(moon.dec) - Math.sin(moon.dec) * Math.cos(h)
  );
  const cosPhi = clamp(
    Math.sin(sun.dec) * Math.sin(moon.dec) +
      Math.cos(sun.dec) * Math.cos(moon.dec) * Math.cos(sun.ra - moon.ra),
    -1,
    1
  );
  const angPhi = Math.acos(cosPhi);
  const sunDistKm = 149598000;
  const inc = Math.atan2(
    sunDistKm * Math.sin(angPhi),
    moon.distKm - sunDistKm * Math.cos(angPhi)
  );
  const fraction = (1 + Math.cos(inc)) * 0.5;
  const illumAngle = Math.atan2(
    Math.cos(sun.dec) * Math.sin(sun.ra - moon.ra),
    Math.sin(sun.dec) * Math.cos(moon.dec) -
      Math.cos(sun.dec) * Math.sin(moon.dec) * Math.cos(sun.ra - moon.ra)
  );
  const limbAngleDeg = (pa - illumAngle) * RAD - 90;

  return {
    altitude: refractedAlt * RAD,
    azimuth: azDeg,
    fraction,
    limbAngle: limbAngleDeg
  };
}

function bisectHorizon(lo, hi, target, rising) {
  let low = lo;
  let high = hi;
  for (let i = 0; i < 16; i += 1) {
    const mid = (low + high) / 2;
    const alt = sunPositionAt(new Date(mid), HARBIN_LAT, HARBIN_LON).altitude;
    if (rising) {
      if (alt < target) low = mid;
      else high = mid;
    } else if (alt >= target) {
      low = mid;
    } else {
      high = mid;
    }
  }
  return (low + high) / 2;
}

/**
 * 哈尔滨指定公历日的日出/正午/日落信息（带缓存）。
 * @param {{year:number, month:number, day:number}} parts
 */
export function harbinDailyEvents(parts) {
  const key = dayKey(parts);
  const cached = eventsCache.get(key);
  if (cached) return cached;

  const midnightMs = harbinMidnight(parts);
  const stepMs = 6 * 60 * 1000;
  const totalSteps = 240;
  const horizon = -0.833;

  let bestNoonMs = midnightMs + 12 * 3600 * 1000;
  let bestAlt = -90;
  let riseLo = 0;
  let riseHi = 0;
  let setLo = 0;
  let setHi = 0;
  let hasRise = false;
  let hasSet = false;

  let prevMs = midnightMs;
  let prevAlt = sunPositionAt(new Date(prevMs), HARBIN_LAT, HARBIN_LON).altitude;
  if (prevAlt > bestAlt) {
    bestAlt = prevAlt;
    bestNoonMs = prevMs;
  }

  for (let i = 1; i <= totalSteps; i += 1) {
    const curMs = midnightMs + i * stepMs;
    const curAlt = sunPositionAt(new Date(curMs), HARBIN_LAT, HARBIN_LON).altitude;
    if (curAlt > bestAlt) {
      bestAlt = curAlt;
      bestNoonMs = curMs;
    }
    if (!hasRise && prevAlt < horizon && curAlt >= horizon) {
      riseLo = prevMs;
      riseHi = curMs;
      hasRise = true;
    }
    if (!hasSet && prevAlt >= horizon && curAlt < horizon) {
      setLo = prevMs;
      setHi = curMs;
      hasSet = true;
    }
    prevMs = curMs;
    prevAlt = curAlt;
  }

  let noonLo = bestNoonMs - stepMs;
  let noonHi = bestNoonMs + stepMs;
  for (let i = 0; i < 18; i += 1) {
    const m1 = noonLo + (noonHi - noonLo) / 3;
    const m2 = noonHi - (noonHi - noonLo) / 3;
    const a1 = sunPositionAt(new Date(m1), HARBIN_LAT, HARBIN_LON).altitude;
    const a2 = sunPositionAt(new Date(m2), HARBIN_LAT, HARBIN_LON).altitude;
    if (a1 < a2) noonLo = m1;
    else noonHi = m2;
  }
  const noonMs = (noonLo + noonHi) / 2;

  const riseMs = hasRise ? bisectHorizon(riseLo, riseHi, horizon, true) : midnightMs + 6 * 3600 * 1000;
  const setMs = hasSet ? bisectHorizon(setLo, setHi, horizon, false) : midnightMs + 18 * 3600 * 1000;

  const riseAz = sunPositionAt(new Date(riseMs), HARBIN_LAT, HARBIN_LON).azimuth;
  const setAz = sunPositionAt(new Date(setMs), HARBIN_LAT, HARBIN_LON).azimuth;

  const events = {
    sunrise: new Date(riseMs),
    noon: new Date(noonMs),
    sunset: new Date(setMs),
    sunriseAzimuth: riseAz,
    sunsetAzimuth: setAz
  };

  eventsCache.set(key, events);
  if (eventsCache.size > EVENTS_CACHE_LIMIT) {
    const firstKey = eventsCache.keys().next().value;
    eventsCache.delete(firstKey);
  }
  return events;
}

/** 计算给定时刻哈尔滨的太阳、月亮位置与月相状态。 */
export function harbinCelestialAt(instant = new Date()) {
  const parts = harbinParts(instant);
  const events = harbinDailyEvents(parts);

  const sun = sunPositionAt(instant, HARBIN_LAT, HARBIN_LON);
  const moon = moonStateAt(instant, HARBIN_LAT, HARBIN_LON);

  const bearing = sun.azimuth;
  const morning = instant.getTime() < events.noon.getTime();
  let solarX;
  if (morning) {
    let denom = 180 - events.sunriseAzimuth;
    if (Math.abs(denom) < 1e-3) denom = 60;
    solarX = 0.69 - 0.21 * (180 - bearing) / denom;
  } else {
    let denom = events.sunsetAzimuth - 180;
    if (Math.abs(denom) < 1e-3) denom = 60;
    solarX = 0.69 + 0.17 * (bearing - 180) / denom;
  }
  solarX = clamp(solarX, 0.48, 0.86);

  return {
    sun,
    moon,
    fraction: clamp(moon.fraction, 0, 1),
    limbAngle: moon.limbAngle,
    morning,
    solarX
  };
}

/** 昼夜暗度 [0=白昼, 1=深夜]。 */
export function skyDarkness(sky) {
  return fade(sky.sun.altitude, -12, 15);
}

/** 蓝调时刻权重。 */
export function skyBlueHour(sky) {
  return fade(sky.sun.altitude, -12, -6);
}

/** 暮光/曙光权重。 */
export function skyTwilight(sky) {
  return fade(sky.sun.altitude, -6, -0.833);
}

/** 星空可见度。 */
export function skyStars(sky) {
  return 0.56 * skyBlueHour(sky) + 0.44 * skyTwilight(sky);
}

/** 白昼光照权重。 */
export function skyDay(sky) {
  return 1 - fade(sky.sun.altitude, 0, 15);
}

/** 月光照亮强度。 */
export function skyMoonlight(sky) {
  return sky.fraction * (1 - fade(sky.moon.altitude, 0, 6)) * skyDarkness(sky);
}
