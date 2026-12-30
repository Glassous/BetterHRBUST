// This is a review of the explicitly listed courses, not the degree GPA or the
// catalogue's required-only credit total. Do not infer programme policy from names.
const totals = new Set([
  '总计',
  '合计',
  '全部课程',
  '毕业要求',
  '培养方案总计'
]);
const key = (v) => String(v ?? '').trim();
const cents = (v) => {
  if (typeof v !== 'number' || !Number.isFinite(v) || v < 0 || v > 1e5)
    return null;
  const raw = v * 100,
    rounded = Math.round(raw);
  return Math.abs(raw - rounded) < 1e-5 ? rounded : null;
};
const review = () => ({ state: 'review', creditGap: null, countGap: null });
export const isPlanSummary = g => totals.has(key(g?.name));
export const groupIdentity = (g) => key(g?.id) || key(g?.name);
export const publishedPlanScore = (s) =>
  !!s &&
  !s.pending &&
  key(s.score) !== '' &&
  !/^(?:待出分?|未出分?|待公布|未录入|缓考|--?|—)$/.test(key(s.score));
// Older software-engineering plans used four courses. The source count is
// still shown verbatim; avoid declaring completion from conflicting rules.
const mayUseSoftwareRule = major => {
  const name = key(major).toLowerCase();
  return ['', '-', '--', '—', '未知', '未同步', '未登记', '080902'].includes(name) ||
    name.includes('软件工程') || name.includes('software engineering');
};
export function planGroupGaps(groups = [], scores = [], major = '') {
  const out = new Map();
  if (!scores.some(publishedPlanScore)) return out;
  const published = scores.filter(
    (s) => publishedPlanScore(s) && s.passed === true
  );
  const active = groups.filter(
    (g) => groupIdentity(g) && !isPlanSummary(g)
  );
  const owners = new Map(),
    ids = new Map();
  for (const g of active) {
    const id = groupIdentity(g);
    ids.set(id, (ids.get(id) || 0) + 1);
    for (const c of g.courses ?? []) {
      const code = key(c.code);
      if (!code) continue;
      if (!owners.has(code)) owners.set(code, new Set());
      owners.get(code).add(id);
    }
  }
  for (const g of active) {
    const id = groupIdentity(g),
      target = cents(g.requiredCredits),
      count = g.requiredCourses;
    out.set(id, review());
    if (
      ids.get(id) !== 1 ||
      g.requirementsKnown === false ||
      target === null ||
      !Number.isSafeInteger(count) ||
      count < 0 ||
      !(target || count)
    )
      continue;
    if (/专业(?:方向)?(?:选修|限选)/.test(g.name) && mayUseSoftwareRule(major) && count !== 4) {
      out.set(id, { ...review(), state: count > 0 ? 'countPolicy' : 'countUnknown' });
      continue;
    }
    const listed = new Map(),
      names = new Set(),
      earned = new Map();
    let uncertain = false;
    for (const course of g.courses ?? []) {
      const code = key(course.code),
        value = cents(course.credit);
      names.add(key(course.name));
      if (
        !code ||
        value === null ||
        owners.get(code)?.size !== 1 ||
        (listed.has(code) && listed.get(code) !== value)
      ) {
        uncertain = true;
        break;
      }
      listed.set(code, value);
    }
    if (
      uncertain ||
      !listed.size ||
      listed.size < count ||
      [...listed.values()].reduce((a, b) => a + b, 0) < target
    )
      continue;
    for (const score of published) {
      const code = key(score.courseId);
      if (!listed.has(code)) {
        if (
          (!code &&
            key(score.courseName) &&
            names.has(key(score.courseName))) ||
          (key(score.courseGroup) && key(score.courseGroup) === key(g.name))
        ) {
          uncertain = true;
          break;
        }
        continue;
      }
      const value = cents(score.credit);
      if (
        value === null ||
        (value === 0 && listed.get(code) > 0) ||
        (earned.has(code) && earned.get(code) !== value)
      ) {
        uncertain = true;
        break;
      }
      earned.set(code, value);
    }
    if (uncertain) continue;
    const creditGap =
      target > 0
        ? Math.max(
            0,
            target - [...earned.values()].reduce((a, b) => a + b, 0)
          ) / 100
        : null;
    const countGap = count > 0 ? Math.max(0, count - earned.size) : null;
    out.set(id, {
      state: creditGap || countGap ? 'gap' : 'met',
      creditGap,
      countGap
    });
  }
  return out;
}
export function gapLabel(row) {
  if (!row) return '';
  if (row.state === 'review') return '课组要求或课程归属待核对';
  if (row.state === 'countPolicy') return '教务门数与软件工程旧版的 4 门口径不同，需核对本届方案';
  if (row.state === 'countUnknown') return '教务只列了学分，软件工程旧版另有门数要求，需核对本届方案';
  if (row.state === 'met') return '已达到本组列明的要求';
  return (
    '按已出成绩还差 ' +
    [
      row.creditGap > 0 && row.creditGap + ' 学分',
      row.countGap > 0 && row.countGap + ' 门'
    ]
      .filter(Boolean)
      .join('、')
  );
}
