import assert from 'node:assert/strict';
import { resolveScheduleAdvance } from '../src/utils/timetableDates.js';
import { resolveFestivalTheme } from '../src/utils/festivalThemes.js';

const cells = [
  { id: 'c1', courseName: '高等数学', day: 5, sectionIndex: 1, weeks: '1-12周' },
  { id: 'c2', courseName: '大学英语', day: 1, sectionIndex: 2, weeks: '1-12周' }
];

// Friday of week 11 at 12:00 -> today finished, week finished, next week = 12
const friNoon = new Date(2026, 10, 13, 12, 0, 0);
const adv1 = resolveScheduleAdvance({
  rawCells: cells,
  currentWeek: 11,
  semesterTeachingWeeks: 19,
  isSchoolHoliday: false,
  now: friNoon
});
assert.equal(adv1.todayFinished, true);
assert.equal(adv1.weekFinished, true);
assert.equal(adv1.hasNextWeek, true);
assert.equal(adv1.nextWeek, 12);
assert.equal(adv1.semesterCoursesFinished, false);

// Friday at 09:00 -> section 1 ongoing
const friMorning = new Date(2026, 10, 13, 9, 0, 0);
const adv2 = resolveScheduleAdvance({
  rawCells: cells,
  currentWeek: 11,
  semesterTeachingWeeks: 19,
  isSchoolHoliday: false,
  now: friMorning
});
assert.equal(adv2.todayFinished, false);
assert.equal(adv2.weekFinished, false);

// Sunday of week 12 at 20:00 -> semester courses finished
const sunW12 = new Date(2026, 10, 22, 20, 0, 0);
const adv3 = resolveScheduleAdvance({
  rawCells: cells,
  currentWeek: 12,
  semesterTeachingWeeks: 19,
  isSchoolHoliday: false,
  now: sunW12
});
assert.equal(adv3.todayFinished, true);
assert.equal(adv3.weekFinished, true);
assert.equal(adv3.semesterCoursesFinished, true);
assert.equal(adv3.hasNextWeek, false);

// Festival tests: fixed & dynamic dates
assert.equal(resolveFestivalTheme(new Date(2025, 1, 2))?.id, 'setsubun');
assert.equal(resolveFestivalTheme(new Date(2026, 0, 1))?.id, 'new_year');
assert.equal(resolveFestivalTheme(new Date(2026, 1, 3))?.id, 'setsubun');
assert.equal(resolveFestivalTheme(new Date(2026, 1, 16))?.id, 'chuxi');
assert.equal(resolveFestivalTheme(new Date(2026, 1, 17))?.id, 'spring_festival');
assert.equal(resolveFestivalTheme(new Date(2030, 1, 3))?.id, 'spring_festival');
assert.equal(resolveFestivalTheme(new Date(2026, 2, 3))?.id, 'lantern_festival');
assert.equal(resolveFestivalTheme(new Date(2026, 3, 5))?.id, 'easter');
assert.equal(resolveFestivalTheme(new Date(2027, 2, 28))?.id, 'easter');
assert.equal(resolveFestivalTheme(new Date(2026, 5, 19))?.id, 'dragon_boat');
assert.equal(resolveFestivalTheme(new Date(2026, 8, 25))?.id, 'mid_autumn');
assert.equal(resolveFestivalTheme(new Date(2026, 9, 31))?.id, 'halloween');
assert.equal(resolveFestivalTheme(new Date(2025, 10, 5))?.id, 'yi_peng');
assert.equal(resolveFestivalTheme(new Date(2026, 10, 24))?.id, 'yi_peng');
assert.equal(resolveFestivalTheme(new Date(2027, 10, 14))?.id, 'yi_peng');
assert.equal(resolveFestivalTheme(new Date(2026, 10, 26))?.id, 'thanksgiving');
assert.equal(resolveFestivalTheme(new Date(2027, 10, 25))?.id, 'thanksgiving');
assert.equal(resolveFestivalTheme(new Date(2026, 11, 24))?.id, 'christmas_eve');
assert.equal(resolveFestivalTheme(new Date(2026, 11, 25))?.id, 'christmas');
assert.equal(resolveFestivalTheme(new Date(2026, 11, 26)), null);

console.log('test-schedule-advance.mjs passed');
