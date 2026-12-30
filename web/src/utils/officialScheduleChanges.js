import { isCourseActiveInWeek } from './courseWeeks.js';
import { TIMETABLE_DAY_NAMES } from './timetableOverrides.js';

const txt = value => String(value ?? '').trim().replace(/\s+/g, ' ');
const compare = (a, b) => a < b ? -1 : a > b ? 1 : 0;
const key = row => JSON.stringify(row);
const slot = row => JSON.stringify([row.day, row.sectionIndex]);
const identity = row => JSON.stringify([row.courseName, row.courseSeq, row.teacher, row.hoursType]);

// HTML 单元格 id 标识的是星期与节位，同一排多门不同课程的后缀可以完全一样。
function rowOf(cell) {
  return {
    courseName: txt(cell.courseName), courseSeq: txt(cell.courseSeq), teacher: txt(cell.teacher),
    hoursType: txt(cell.hoursType), day: Number(cell.day), sectionIndex: Number(cell.sectionIndex),
    weeks: txt(cell.weeks), location: txt(cell.location)
  };
}

export function officialTermId(year, term) {
  const raw = txt(year), t = txt(term);
  if (!/^\d{1,4}$/.test(raw) || !['1','2'].includes(t)) return '';
  const value = Number(raw);
  if (value <= 0) return '';
  const normalized = value < 200 ? value + 1980 : value;
  return normalized >= 1000 && normalized <= 9999 ? `${normalized}-${t}` : '';
}

export function officialScope(account, studentId, year, term) {
  const fields = [txt(account), txt(studentId), officialTermId(year, term)];
  return fields.every(Boolean) ? JSON.stringify(fields) : '';
}

// School calendar is expressed in Shanghai dates, regardless of the browser's timezone.
export function schoolDateKey(date = new Date()) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit'
  }).formatToParts(date);
  const get = part => parts.find(p => p.type === part)?.value || '';
  return `${get('year')}-${get('month')}-${get('day')}`;
}

export function verifiedOfficialScope(account, sid, year, term, calendarLabel = '') {
  const scope = officialScope(account, sid, year, term);
  if (!scope || !calendarLabel) return scope;
  const expected = /^(\d{4}) (春|秋)$/.exec(calendarLabel);
  return expected && officialTermId(year, term) === `${expected[1]}-${expected[2] === '春' ? 1 : 2}` ? scope : '';
}

export function officialJournalRevision(journal) {
  return usableJournal(journal) ? JSON.stringify([journal.scope,journal.reference,journal.latest]) : '';
}

const valid = row => row && !row.isCustomCourse && txt(row.courseName) && Number.isInteger(row.day) && row.day >= 1 && row.day <= 7 &&
  Number.isInteger(row.sectionIndex) && row.sectionIndex >= 1 && row.sectionIndex <= 6;

export function usableJournal(journal) {
  return journal?.version === 1 && typeof journal.scope === 'string' &&
    Array.isArray(journal.reference) && journal.reference.every(valid) &&
    Array.isArray(journal.latest) && journal.latest.every(valid);
}

function bucket(rows, by) {
  const groups = new Map();
  for (const row of rows) {
    const id = by(row);
    if (!groups.has(id)) groups.set(id, []);
    groups.get(id).push(row);
  }
  return groups;
}

export function diffOfficialRows(before, after) {
  const changes = [];
  const old = bucket(before, key);
  const fresh = [];
  for (const row of after) {
    const matches = old.get(key(row));
    if (matches?.length) matches.pop();
    else fresh.push(row);
  }
  const prev = bucket([...old.values()].flat(), identity);
  const next = bucket(fresh, identity);
  for (const group of new Set([...prev.keys(), ...next.keys()])) {
    let origins = prev.get(group) || [];
    let targets = next.get(group) || [];
    // 同课多个时段先配原位，避免把 A 教室和 B 教室的修改串在一起。
    const exemplar = origins[0] || targets[0];
    if (exemplar.courseSeq || exemplar.teacher) {
      const os = bucket(origins, slot), ts = bucket(targets, slot);
      const usedO = new Set(), usedT = new Set();
      const pair = (a, b) => {
        usedO.add(a); usedT.add(b);
        const kinds = [];
        if (a.day !== b.day || a.sectionIndex !== b.sectionIndex || a.weeks !== b.weeks) kinds.push('时间调整');
        if (a.location !== b.location) kinds.push('教室调整');
        changes.push({ label: kinds.join('、'), before: a, after: b });
      };
      for (const [s, aa] of os) {
        const bb = ts.get(s);
        if (aa.length === 1 && bb?.length === 1) pair(aa[0], bb[0]);
      }
      origins = origins.filter(r => !usedO.has(r)); targets = targets.filter(r => !usedT.has(r));
      if (origins.length === 1 && targets.length === 1) {
        pair(origins[0], targets[0]); continue;
      }
    }
    // 剩余时段有多种配法，或只有课程名称，不擅自猜测两项是同一次课。
    for (const row of origins) changes.push({ label: '移出课表', before: row, after: null });
    for (const row of targets) changes.push({ label: '新增排课', before: null, after: row });
  }
  return changes;
}

// reference 是上次确认时的课表；未读期间多次同步仍能看到之前的变化。
// 只保存这两个快照；它们不含教务原始 HTML，也不包含手动课、考试或私有备注。
export function advanceOfficialJournal(journal, scope, cells) {
  if (!scope || !Array.isArray(cells) || !cells.every(valid)) return journal;
  const latest = cells.map(rowOf).sort((a,b) => compare(key(a),key(b)));
  if (!usableJournal(journal) || journal.scope !== scope)
    return { version: 1, scope, reference: latest, latest, read: true };
  if (key(journal.latest) === key(latest)) return journal;
  return { version: 1, scope, reference: journal.read ? journal.latest : journal.reference, latest, read: false };
}

export function localScheduleNotes(change, moves, cancellations) {
  const row = change.before;
  if (!row) return [];
  const match = rec => {
    const s = rec?.sourceMatch;
    return s && txt(s.courseName) === row.courseName && (s.courseSeq || s.originTeacher) &&
      (!s.courseSeq || txt(s.courseSeq) === row.courseSeq) && (!s.originTeacher || txt(s.originTeacher) === row.teacher) &&
      Number(s.originDay) === row.day && Number(s.originCombineSection) === row.sectionIndex &&
      (!s.originLocation || txt(s.originLocation) === row.location) && isCourseActiveInWeek(row, rec.week);
  };
  return [
    ...moves.filter(match).map(r => `第${r.week}周已调到${r.targetWeek && r.targetWeek !== r.week ? "第" + r.targetWeek + "周 " : ""}${TIMETABLE_DAY_NAMES[r.targetDay - 1]}第${r.targetSectionMode === 'base' ? r.targetBaseSection + '小节' : r.targetCombineSection + '大节'}${r.location ? ' · ' + r.location : ''}`),
    ...cancellations.filter(match).map(r => `第${r.week}周已标记为停课`)
  ];
}
