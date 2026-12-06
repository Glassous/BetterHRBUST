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
    id: 'halloween',
    title: '万圣节快乐',
    subtitle: '不给糖就捣蛋，祝你今晚开心！',
    badge: '万圣节彩蛋',
    match: (_, month, day) => month === 10 && day === 31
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
