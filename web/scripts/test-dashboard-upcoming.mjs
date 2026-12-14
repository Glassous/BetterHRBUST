import assert from 'node:assert/strict';
import { resolveDashboardUpcoming } from '../src/utils/dashboardUpcoming.js';
import { resolveScheduleAdvance } from '../src/utils/timetableDates.js';

function cell(id, day, sectionIndex, courseName, weeks = '1-16周') {
  return {
    id,
    courseId: id.toUpperCase(),
    day,
    sectionIndex,
    sectionLabel: `第${sectionIndex * 2 - 1},${sectionIndex * 2}节`,
    courseName,
    courseSeq: '01',
    location: '东1-101',
    teacher: '张老师',
    weeks,
    hoursType: '理论'
  };
}

function buildPlan(cells, currentWeek, now, weekForDate, semesterTeachingWeeks = 19) {
  const advance = resolveScheduleAdvance({
    rawCells: cells,
    currentWeek,
    semesterTeachingWeeks,
    isSchoolHoliday: false,
    now,
    weekForDate
  });
  const plan = resolveDashboardUpcoming({
    rawCells: cells,
    currentWeek,
    semesterTeachingWeeks,
    now,
    weekForDate,
    advance
  });
  return { advance, plan };
}

// 1. 今日仍有课：后续第 3 大节
{
  const monday = new Date(2026, 10, 9, 10, 0);
  const cells = [
    cell('c1', 1, 1, '高等数学'),
    cell('c2', 1, 3, '大学物理'),
    cell('c3', 2, 1, '大学英语')
  ];
  const { plan } = buildPlan(cells, 11, monday, () => 11);
  assert.ok(plan);
  assert.equal(plan.isToday, true);
  assert.equal(plan.targetWeek, 11);
  assert.equal(plan.targetDay, 1);
  assert.deepEqual(plan.courses.map(c => c.courseName), ['大学物理']);
  assert.equal(plan.headerPrefix, '下一节');
  assert.equal(plan.pillLabel, '1 节待上');
}

// 2. 今日结束、明日有课
{
  const monday = new Date(2026, 10, 9, 20, 0);
  const cells = [cell('c1', 1, 1, '高等数学'), cell('c2', 2, 2, '数据结构')];
  const { plan } = buildPlan(cells, 11, monday, () => 11);
  assert.ok(plan);
  assert.equal(plan.isToday, false);
  assert.equal(plan.isTomorrow, true);
  assert.equal(plan.isNextWeek, false);
  assert.equal(plan.targetWeek, 11);
  assert.equal(plan.targetDay, 2);
  assert.equal(plan.headerPrefix, '明日第一节');
  assert.equal(plan.pillLabel, '明日 1 节');
}

// 3. 明日空、本周周四有课
{
  const tuesday = new Date(2026, 10, 10, 12, 0);
  const cells = [cell('c1', 2, 1, '高等数学'), cell('c2', 4, 1, '操作系统')];
  const { plan } = buildPlan(cells, 11, tuesday, () => 11);
  assert.ok(plan);
  assert.equal(plan.isToday, false);
  assert.equal(plan.isTomorrow, false);
  assert.equal(plan.isNextWeek, false);
  assert.equal(plan.targetWeek, 11);
  assert.equal(plan.targetDay, 4);
  assert.equal(plan.headerPrefix, '周四第一节');
  assert.equal(plan.pillLabel, '周四 1 节');
}

// 4. 周五本周结束、自动显示下周一
{
  const friday = new Date(2026, 10, 13, 12, 0);
  const cells = [
    cell('c1', 5, 1, '高等数学'),
    cell('c2', 1, 2, '线性代数'),
    cell('c3', 1, 4, '计算机网络')
  ];
  const { advance, plan } = buildPlan(cells, 11, friday, () => 11);
  assert.equal(advance.weekFinished, true);
  assert.ok(plan);
  assert.equal(plan.isToday, false);
  assert.equal(plan.isTomorrow, false);
  assert.equal(plan.isNextWeek, true);
  assert.equal(plan.targetWeek, 12);
  assert.equal(plan.targetDay, 1);
  assert.deepEqual(plan.courses.map(c => c.courseName), ['线性代数', '计算机网络']);
  assert.equal(plan.headerPrefix, '下周一第一节');
  assert.equal(plan.pillLabel, '第 12 周 · 2 节');
}

// 5. 周日晚上、明日进入下周
{
  const sunday = new Date(2026, 10, 15, 21, 0);
  const cells = [cell('c1', 1, 1, '编译原理')];
  const weekForDate = date => (date.getDate() === 15 ? 11 : 12);
  const { plan } = buildPlan(cells, 11, sunday, weekForDate);
  assert.ok(plan);
  assert.equal(plan.isTomorrow, true);
  assert.equal(plan.isNextWeek, true);
  assert.equal(plan.targetWeek, 12);
  assert.equal(plan.targetDay, 1);
  assert.equal(plan.headerPrefix, '下周 · 明日第一节');
  assert.equal(plan.pillLabel, '第 12 周 · 1 节');
}

// 6. 下周空、继续寻找第 13 周周三
{
  const friday = new Date(2026, 10, 13, 12, 0);
  const cells = [
    cell('c1', 5, 1, '高等数学', '11周'),
    cell('c2', 3, 1, '实训课程', '13周')
  ];
  const { plan } = buildPlan(cells, 11, friday, () => 11);
  assert.ok(plan);
  assert.equal(plan.targetWeek, 13);
  assert.equal(plan.targetDay, 3);
  assert.equal(plan.weeksAhead, 2);
  assert.equal(plan.headerPrefix, '第 13 周周三第一节');
  assert.equal(plan.pillLabel, '第 13 周 · 1 节');
}

// 7. 学期课程全部结束返回 null
{
  const sunday = new Date(2026, 10, 22, 20, 0);
  const cells = [cell('c1', 5, 1, '高等数学', '1-12周')];
  const weekForDate = date => (date.getDate() === 22 ? 12 : 13);
  const { advance, plan } = buildPlan(cells, 12, sunday, weekForDate);
  assert.equal(advance.semesterCoursesFinished, true);
  assert.equal(plan, null);
}

console.log('test-dashboard-upcoming.mjs passed');
