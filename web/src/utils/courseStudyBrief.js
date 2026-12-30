import { parseExamDateTime } from './examTime.js';

const clean = value => String(value ?? '').trim();
const campusTimestamp = date => Date.UTC(
  date.getFullYear(), date.getMonth(), date.getDate(),
  date.getHours() - 8, date.getMinutes()
);

// The academic site publishes campus wall times, including for students viewing abroad.
function scheduledExam(exam, now) {
  const time = clean(exam.time);
  const parsed = parseExamDateTime(time);
  const d = time.match(/(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})/);
  if (!parsed || !d || parsed.date.getMonth() + 1 !== Number(d[2]) ||
      parsed.date.getDate() !== Number(d[3])) return { status: 'undated', order: Infinity, exam };
  const day = campusTimestamp(parsed.date);
  const end = parsed.end ? campusTimestamp(parsed.end) : day + 86400000;
  if (end <= now) return null;
  const start = parsed.start && campusTimestamp(parsed.start);
  return {
    status: start !== null && start <= now ? 'ongoing' : 'next',
    order: start ?? end - 1,
    dateOnly: !parsed.start, exam
  };
}

// An exam with a code never falls back to a different code with a similar name.
// Compare names against the entire known course list, not the search results.
export function upcomingExamByCourse(courses, exams, now) {
  const byName = new Map();
  const ids = new Set();
  for (const course of courses) {
    const id = clean(course.id);
    const name = clean(course.name);
    if (!id) continue;
    ids.add(id);
    if (!name) continue;
    if (!byName.has(name)) byName.set(name, new Set());
    byName.get(name).add(id);
  }
  const result = new Map();
  const ambiguous = new Set();
  for (const exam of exams) {
    const item = scheduledExam(exam, now);
    if (!item) continue;
    let id = clean(exam.courseId);
    if (!id) {
      const candidates = byName.get(clean(exam.courseName));
      if (!candidates?.size) continue;
      if (candidates.size !== 1) {
        for (const candidate of candidates) ambiguous.add(candidate);
        continue;
      }
      [id] = candidates;
    }
    if (!ids.has(id)) continue;
    const best = result.get(id);
    if (!best || item.order < best.order) {
      result.set(id, item);
    } else if (item.order === best.order && item.status !== 'undated' &&
               clean(item.exam.location) !== clean(best.exam.location)) {
      best.roomConflict = true;
    }
  }
  for (const id of ambiguous) {
    if (!result.has(id)) result.set(id, { status: 'ambiguous' });
  }
  return result;
}
