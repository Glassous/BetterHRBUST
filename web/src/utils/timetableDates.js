import { semesterOn } from './schoolCalendar.js';
import { isCourseActiveInWeek } from './courseWeeks.js';
import { hasCourseEnded } from './periodTimes.js';
import { buildEffectiveTimetableCells } from './timetableOverrides.js';
import { parseExamDateTime } from './examTime.js';
import { resolveFestivalTheme } from './festivalThemes.js';

/** 按当前教学周所在周的周一计算所选周，使用本地日期避免时区导致跨日。 */
export function timetableDayDate(currentWeek, selectedWeek, day, today = new Date()) {
  if (day < 1 || day > 7 || Number.isNaN(today.getTime())) return '';
  // currentWeek 仅在未知学期的兜底路径参与计算，保留旧的 1..26 宽松上限；
  if (!Number.isInteger(currentWeek) || currentWeek < 1 || currentWeek > 26) return '';
  const semester = semesterOn(today);
  // selectedWeek 才是真正定位的周次：已知学期按教学周上限约束，避免旧缓存/翻页把 20..26 当作教学周误用；未知学期沿用 1..26 兜底。
  const maxWeek = semester ? semester.teachingWeeks : 26;
  if (!Number.isInteger(selectedWeek) || selectedWeek < 1 || selectedWeek > maxWeek) return '';
  if (semester) {
    const [year,month,dayOfMonth]=semester.startDate.split('-').map(Number);
    const date=new Date(year,month-1,dayOfMonth+(selectedWeek-1)*7+day-1);
    return `${String(date.getMonth()+1).padStart(2,'0')}/${String(date.getDate()).padStart(2,'0')}`;
  }
  const date = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  date.setDate(date.getDate() - (date.getDay() + 6) % 7 + (selectedWeek - currentWeek) * 7 + day - 1);
  return `${String(date.getMonth() + 1).padStart(2, '0')}/${String(date.getDate()).padStart(2, '0')}`;
}

/** 判断当前处于寒假还是暑假：秋学期/11~3月为寒假，春学期/4~10月为暑假。 */
export function holidaySeasonOf(today = new Date()) {
  const semester = semesterOn(today);
  if (semester?.label?.includes('秋')) return 'winter';
  if (semester?.label?.includes('春')) return 'summer';
  const m = today.getMonth() + 1;
  return (m >= 11 || m <= 3) ? 'winter' : 'summer';
}

/** 判断是否仍有未结束的考试。 */
export function hasUpcomingExamsList(exams = [], now = new Date()) {
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  return (exams || []).some(exam => {
    if (!exam?.time) return true;
    const parsed = parseExamDateTime(exam.time);
    if (!parsed) return true;
    if (parsed.date > today) return true;
    if (parsed.date < today) return false;
    return !parsed.end || parsed.end.getTime() >= now.getTime();
  });
}

/** 判断今日/本周/本学期课程是否已全部结束，并给出下一天与下周目标。 */
export function resolveScheduleAdvance({
  rawCells = [],
  reschedules = [],
  customCourses = [],
  cancelledCourses = [],
  exams = [],
  currentWeek = 1,
  semesterTeachingWeeks = 20,
  isSchoolHoliday = false,
  now = new Date(),
  weekForDate = null
}) {
  const tomorrow = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
  const tomorrowDay = tomorrow.getDay() || 7;
  const holidaySeason = holidaySeasonOf(now);
  const activeFestival = resolveFestivalTheme(now);
  const hasUpcomingExams = hasUpcomingExamsList(exams, now);
  if (isSchoolHoliday) {
    return {
      todayFinished: true,
      weekFinished: true,
      semesterCoursesFinished: true,
      hasUpcomingExams,
      holidaySeason,
      activeFestival,
      tomorrow,
      tomorrowDay,
      tomorrowWeek: null,
      nextWeek: currentWeek,
      hasNextWeek: false
    };
  }

  const todayDay = now.getDay() || 7;
  const currentCells = buildEffectiveTimetableCells({
    rawCells,
    week: currentWeek,
    viewMode: 'combine',
    reschedules,
    customCourses,
    cancelledCourses,
    exams,
    weekForDate
  });
  const activeCurrent = currentCells.filter(
    c => !c.isMovedOut && !c.isCancelled && isCourseActiveInWeek(c, currentWeek)
  );
  const todayRemaining = activeCurrent.filter(
    c => c.day === todayDay && !hasCourseEnded(c, now, 'combine')
  );
  const todayFinished = todayRemaining.length === 0;
  const weekFinished = todayFinished && !activeCurrent.some(c => c.day > todayDay);

  let hasFutureWeekCourses = false;
  if (weekFinished && currentWeek < semesterTeachingWeeks) {
    for (let w = currentWeek + 1; w <= semesterTeachingWeeks; w++) {
      const cells = buildEffectiveTimetableCells({
        rawCells,
        week: w,
        viewMode: 'combine',
        reschedules,
        customCourses,
        cancelledCourses,
        exams,
        weekForDate
      });
      if (cells.some(c => !c.isMovedOut && !c.isCancelled && isCourseActiveInWeek(c, w))) {
        hasFutureWeekCourses = true;
        break;
      }
    }
  } else if (!weekFinished) {
    hasFutureWeekCourses = true;
  }

  const semesterCoursesFinished = weekFinished && !hasFutureWeekCourses;
  const computedTomorrowWeek = weekForDate
    ? weekForDate(tomorrow)
    : (todayDay === 7
      ? (currentWeek < semesterTeachingWeeks ? currentWeek + 1 : null)
      : currentWeek);
  const tomorrowWeek = computedTomorrowWeek != null && computedTomorrowWeek <= semesterTeachingWeeks
    ? computedTomorrowWeek
    : null;
  const hasNextWeek = weekFinished && !semesterCoursesFinished && currentWeek < semesterTeachingWeeks;

  return {
    todayFinished,
    weekFinished,
    semesterCoursesFinished,
    hasUpcomingExams,
    holidaySeason,
    activeFestival,
    tomorrow,
    tomorrowDay,
    tomorrowWeek,
    nextWeek: hasNextWeek ? currentWeek + 1 : currentWeek,
    hasNextWeek
  };
}
