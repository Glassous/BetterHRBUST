/** 计算公历 year 年的复活节主日（Meeus/Jones/Butcher 算法），返回 { month, day }。 */
export function computeEasterSunday(year) {
  const a = year % 19;
  const b = Math.floor(year / 100);
  const c = year % 100;
  const d = Math.floor(b / 4);
  const e = b % 4;
  const f = Math.floor((b + 8) / 25);
  const g = Math.floor((b - f + 1) / 3);
  const h = (19 * a + b - d - g + 15) % 30;
  const i = Math.floor(c / 4);
  const k = c % 4;
  const l = (32 + 2 * e + 2 * i - h - k) % 7;
  const m = Math.floor((a + 11 * h + 22 * l) / 451);
  const n = h + l - 7 * m + 114;
  return {
    month: Math.floor(n / 31),
    day: (n % 31) + 1
  };
}

// 1900-2100 年农历压缩表：bit 0..3 为闰月（0 表示无闰月），bit 4..15 为 12..1 月大小月，bit 16 为闰月大小月。
const LUNAR_INFO = [
  0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
  0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
  0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
  0x06566, 0x0d4a0, 0x0ea50, 0x16a95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
  0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
  0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
  0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
  0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
  0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
  0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0,
  0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
  0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
  0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
  0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
  0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
  0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
  0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
  0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
  0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d260,
  0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a4d0, 0x0d150, 0x0f252,
  0x0d520
];

function lunarYearDays(year) {
  const info = LUNAR_INFO[year - 1900];
  let sum = 348;
  for (let m = 1; m <= 12; m += 1) {
    if ((info & (1 << (16 - m))) !== 0) sum += 1;
  }
  if ((info & 0xf) !== 0) {
    sum += (info & 0x10000) !== 0 ? 30 : 29;
  }
  return sum;
}

/** 将 1900-2100 年范围内的非闰农历月日换算为公历日期。 */
export function lunarToSolar(lunarYear, lunarMonth, lunarDay, dayDelta = 0) {
  if (lunarYear < 1900 || lunarYear > 2100 || lunarMonth < 1 || lunarMonth > 12) return null;
  let offset = 0;
  for (let y = 1900; y < lunarYear; y += 1) {
    offset += lunarYearDays(y);
  }
  const info = LUNAR_INFO[lunarYear - 1900];
  const leap = info & 0xf;
  for (let m = 1; m < lunarMonth; m += 1) {
    offset += (info & (1 << (16 - m))) !== 0 ? 30 : 29;
    if (leap > 0 && m === leap) {
      offset += (info & 0x10000) !== 0 ? 30 : 29;
    }
  }
  offset += lunarDay - 1 + dayDelta;
  const dt = new Date(Date.UTC(1900, 0, 31 + offset));
  return {
    year: dt.getUTCFullYear(),
    month: dt.getUTCMonth() + 1,
    day: dt.getUTCDate()
  };
}

function matchLunar(lunarMonth, lunarDay, dayDelta = 0) {
  return (year, month, day) => {
    const s = lunarToSolar(year, lunarMonth, lunarDay, dayDelta);
    return Boolean(s && s.year === year && s.month === month && s.day === day);
  };
}

function computeThanksgivingDay(year) {
  const nov1Dow = new Date(year, 10, 1).getDay();
  return 22 + ((4 - nov1Dow + 7) % 7);
}

/** 节日彩蛋主题注册表：支持固定日期与动态日期解析函数。 */
export const FESTIVAL_THEMES = [
  {
    id: 'new_year',
    title: '元旦快乐',
    subtitle: '新年伊始，万事胜意，祝你元旦快乐！',
    badge: '元旦彩蛋',
    match: (_, month, day) => month === 1 && day === 1
  },
  {
    id: 'chuxi',
    title: '除夕快乐',
    subtitle: '辞旧迎新，阖家团圆，祝你除夕夜平安顺遂！',
    badge: '除夕彩蛋',
    match: matchLunar(1, 1, -1)
  },
  {
    id: 'spring_festival',
    title: '春节快乐',
    subtitle: '岁岁常欢愉，年年皆胜意，祝你新春快乐！',
    badge: '春节彩蛋',
    match: matchLunar(1, 1)
  },
  {
    id: 'lantern_festival',
    title: '元宵节快乐',
    subtitle: '花好月圆，灯火可亲，祝你元宵节快乐！',
    badge: '元宵彩蛋',
    match: matchLunar(1, 15)
  },
  {
    id: 'easter',
    title: '复活节快乐',
    subtitle: '春意盎然，愿惊喜与好运常伴！',
    badge: '复活节彩蛋',
    match: (year, month, day) => {
      const easter = computeEasterSunday(year);
      return month === easter.month && day === easter.day;
    }
  },
  {
    id: 'dragon_boat',
    title: '端午安康',
    subtitle: '粽香飘溢，龙舟竞渡，祝你端午安康顺遂！',
    badge: '端午彩蛋',
    match: matchLunar(5, 5)
  },
  {
    id: 'mid_autumn',
    title: '中秋快乐',
    subtitle: '但愿人长久，千里共婵娟，祝你中秋快乐！',
    badge: '中秋彩蛋',
    match: matchLunar(8, 15)
  },
  {
    id: 'halloween',
    title: '万圣节快乐',
    subtitle: '不给糖就捣蛋，祝你今晚开心！',
    badge: '万圣节彩蛋',
    match: (_, month, day) => month === 10 && day === 31
  },
  {
    id: 'thanksgiving',
    title: '感恩节快乐',
    subtitle: '心怀感恩，岁岁温暖，祝你感恩节快乐！',
    badge: '感恩节彩蛋',
    match: (year, month, day) => month === 11 && day === computeThanksgivingDay(year)
  },
  {
    id: 'christmas_eve',
    title: '平安夜快乐',
    subtitle: '岁岁平安，夜夜好梦，祝你平安夜快乐！',
    badge: '平安夜彩蛋',
    match: (_, month, day) => month === 12 && day === 24
  },
  {
    id: 'christmas',
    title: '圣诞快乐',
    subtitle: '愿冬日暖意与好运常伴，祝你圣诞快乐！',
    badge: '圣诞彩蛋',
    match: (_, month, day) => month === 12 && day === 25
  }
];

/** 解析指定日期命中的节日彩蛋主题（未命中返回 null）。 */
export function resolveFestivalTheme(today = new Date()) {
  if (!(today instanceof Date) || Number.isNaN(today.getTime())) return null;
  const year = today.getFullYear();
  const month = today.getMonth() + 1;
  const day = today.getDate();
  return FESTIVAL_THEMES.find(f => f.match(year, month, day)) || null;
}
