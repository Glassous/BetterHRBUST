/** 节日彩蛋主题注册表：后续新增节日只需在此追加配置并在组件中映射图片即可。 */
export const FESTIVAL_THEMES = [
  {
    id: 'christmas',
    month: 12,
    day: 25,
    title: '圣诞快乐',
    subtitle: '愿冬日暖意与好运常伴，祝你圣诞快乐！',
    badge: '圣诞彩蛋'
  }
];

/** 解析指定日期命中的节日彩蛋主题（未命中返回 null）。 */
export function resolveFestivalTheme(today = new Date()) {
  if (!(today instanceof Date) || Number.isNaN(today.getTime())) return null;
  const month = today.getMonth() + 1;
  const day = today.getDate();
  return FESTIVAL_THEMES.find(f => f.month === month && f.day === day) || null;
}
