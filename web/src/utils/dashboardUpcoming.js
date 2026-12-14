/**
 * 概览页「下节课」统一解析
 *
 * 1:1 对齐 Android `DashboardUpcomingResolver`：
 * 今日有课则展示今日剩余课程；今日已结束则自动顺延至本周后续有课日、
 * 下周（及更后教学周）最近有课日，并给出与 Android 一致的标题与节数胶囊文案。
 */

import { isCourseActiveInWeek } from './courseWeeks.js';
import { getCourseTimeRange, hasCourseEnded } from './periodTimes.js';
import { buildEffectiveTimetableCells } from './timetableOverrides.js';

const WEEKDAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'];

export function weekdayLabel(day) {
  return WEEKDAY_LABELS[day - 1] || `周${day}`;
}

function headerPrefix(plan) {
  const { isToday, isTomorrow, isNextWeek, weeksAhead, targetWeek, targetDay } = plan;
  if (isToday) return '下一节';
  const weekday = weekdayLabel(targetDay);
  if (weeksAhead === 0 && isTomorrow) return '明日第一节';
  if (weeksAhead === 0) return `${weekday}第一节`;
  if (weeksAhead === 1 && isTomorrow) return '下周 · 明日第一节';
  if (weeksAhead === 1) return `下${weekday}第一节`;
  if (isTomorrow) return `第 ${targetWeek} 周 · 明日第一节`;
  return `第 ${targetWeek} 周${weekday}第一节`;
}

function pillLabel(plan) {
  const count = plan.courses.length;
  const { isToday, isTomorrow, weeksAhead, targetWeek, targetDay } = plan;
  if (isToday) return `${count} 节待上`;
  if (weeksAhead === 0 && isTomorrow) return `明日 ${count} 节`;
  if (weeksAhead === 0) return `${weekdayLabel(targetDay)} ${count} 节`;
  return `第 ${targetWeek} 周 · ${count} 节`;
}

/**
 * @param {{
 *   rawCells?: Array,
 *   reschedules?: Array,
 *   customCourses?: Array,
 *   cancelledCourses?: Array,
 *   exams?: Array,
 *   currentWeek?: number,
 *   semesterTeachingWeeks?: number,
 *   now?: Date,
 *   weekForDate?: ((date: Date) => number|null)|null,
 *   advance?: object|null,
 *   currentWeekCells?: Array|null
 * }} options
 * @returns {null|{courses:Array,targetWeek:number,targetDay:number,isToday:boolean,isTomorrow:boolean,isNextWeek:boolean,weeksAhead:number,headerPrefix:string,pillLabel:string}}
 */
export function resolveDashboardUpcoming({
  rawCells = [],
  reschedules = [],
  customCourses = [],
  cancelledCourses = [],
  exams = [],
  currentWeek = null,
  semesterTeachingWeeks = 20,
  now = new Date(),
  weekForDate = null,
  advance = null,
  currentWeekCells = null
} = {}) {
  if (!advance || advance.semesterCoursesFinished) return null;
  if (!Number.isFinite(Number(currentWeek)) || Number(currentWeek) < 1) return null;

  const week = Number(currentWeek);
  const maxWeeks = Math.max(1, Number(semesterTeachingWeeks) || 1);
  const todayDay = now.getDay() || 7;

  const cellsFor = targetWeek => {
    if (targetWeek === week && Array.isArray(currentWeekCells)) return currentWeekCells;
    return buildEffectiveTimetableCells({
      rawCells,
      week: targetWeek,
      viewMode: 'combine',
      reschedules,
      customCourses,
      cancelledCourses,
      exams,
      weekForDate
    });
  };

  const coursesOn = (cells, targetWeek, day, filterEndedAt = null) =>
    (cells || [])
      .filter(
        cell =>
          cell &&
          cell.day === day &&
          !cell.isMovedOut &&
          !cell.isCancelled &&
          isCourseActiveInWeek(cell, targetWeek) &&
          (!filterEndedAt || !hasCourseEnded(cell, filterEndedAt, 'combine'))
      )
      .toSorted((a, b) => {
        const ta = getCourseTimeRange(a, 'combine')?.startMinutes ?? a.sectionIndex * 100;
        const tb = getCourseTimeRange(b, 'combine')?.startMinutes ?? b.sectionIndex * 100;
        return ta - tb;
      });

  // 1. 今日尚未结束的课程
  const todayCells = cellsFor(week);
  const todayList = coursesOn(todayCells, week, todayDay, now);
  if (todayList.length > 0) {
    return makePlan(todayList, week, todayDay, true, false, 0);
  }

  // 2. 今日已结束，但本周后续几天仍有课
  if (!advance.weekFinished) {
    for (let day = todayDay + 1; day <= 7; day += 1) {
      const list = coursesOn(todayCells, week, day);
      if (list.length > 0) {
        const isTomorrow = advance.tomorrowWeek === week && advance.tomorrowDay === day;
        return makePlan(list, week, day, false, isTomorrow, 0);
      }
    }
  }

  // 3. 本周课程已全部结束：向后查找下周（及后续教学周）最近有课的一天
  if (week < maxWeeks) {
    for (let targetWeek = week + 1; targetWeek <= maxWeeks; targetWeek += 1) {
      const weekCells = cellsFor(targetWeek);
      for (let day = 1; day <= 7; day += 1) {
        const list = coursesOn(weekCells, targetWeek, day);
        if (list.length > 0) {
          const isTomorrow = advance.tomorrowWeek === targetWeek && advance.tomorrowDay === day;
          return makePlan(list, targetWeek, day, false, isTomorrow, Math.max(1, targetWeek - week));
        }
      }
    }
  }

  return null;
}

function makePlan(courses, targetWeek, targetDay, isToday, isTomorrow, weeksAhead) {
  const plan = {
    courses,
    targetWeek,
    targetDay,
    isToday,
    isTomorrow,
    isNextWeek: weeksAhead === 1,
    weeksAhead
  };
  plan.headerPrefix = headerPrefix(plan);
  plan.pillLabel = pillLabel(plan);
  return plan;
}
