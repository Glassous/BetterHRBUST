// 教务时间是北京时间，与打开页面的设备时区无关。
const datePart = /^(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})(?:日|(?!\d))/;
const clockPart = /^(\d{1,2}):(\d{2})$/;
const separator = /\s*(?:[-–—~～]+|至|to)\s*/;
const unknown = /^(?:时间)?(?:待定|待通知|未定)$/;

function readDate(text) {
  const m = text.match(datePart);
  if (!m) return null;
  const [y, mo, d] = m.slice(1).map(Number);
  const day = new Date(Date.UTC(y, mo - 1, d));
  if (day.getUTCFullYear() !== y || day.getUTCMonth() !== mo - 1 || day.getUTCDate() !== d) return null;
  const tail = text.slice(m[0].length).trim()
    .replace(/^(?:[（(]\s*(?:星期|周)[一二三四五六日天]\s*[）)]|(?:星期|周)[一二三四五六日天])\s*/, '');
  return { day, tail };
}

function atSchoolTime(day, clock) {
  const m = clock.match(clockPart);
  if (!m || Number(m[1]) > 23 || Number(m[2]) > 59) return null;
  return new Date(day.getTime() + ((Number(m[1]) - 8) * 60 + Number(m[2])) * 60000);
}

export function buildExamIcsEvent(exam) {
  const raw = String(exam.time ?? '').trim().replaceAll('：', ':');
  const parsed = readDate(raw);
  if (!parsed) return null;
  const { day, tail } = parsed;
  const event = {
    summary: `考试: ${exam.courseName}`,
    location: exam.location || '',
    description: `${exam.property || ''} 时间:${exam.time || ''}`.trim()
  };
  if (!tail || unknown.test(tail)) {
    return { ...event, summary: event.summary + '（时间待定）', start: day, timeKind: 'date' };
  }
  const range = separator.exec(tail);
  const first = range ? tail.slice(0, range.index) : tail;
  const start = atSchoolTime(day, first);
  if (!start) return null;
  const result = { ...event, start, timeKind: 'instant', alarmMinutes: 30 };
  if (!range) return result;
  let last = tail.slice(range.index + range[0].length);
  if (!last || unknown.test(last)) return result;
  let endDay = day;
  if (last.startsWith('次日')) {
    endDay = new Date(day.getTime() + 86400000);
    last = last.slice(2).trim();
  } else if (/^\d{4}[-/.年]/.test(last)) {
    const explicit = readDate(last);
    if (!explicit) return null;
    endDay = explicit.day;
    last = explicit.tail;
  }
  const end = atSchoolTime(endDay, last);
  return end && end > start ? { ...result, end } : null;
}
