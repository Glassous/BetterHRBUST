import { countedCourses, gpaOf, isRequired, parseScoreValue } from './stats.js';

// Store input scores and weights in hundredths so an exact 60 does not turn into 59.99999.
function hundredths(value) {
  const s = String(value ?? '').trim();
  if (!/^\d{1,3}(?:\.\d{1,2})?$/.test(s)) return null;
  const [whole, fraction = ''] = s.split('.');
  const n = Number(whole) * 100 + Number(fraction.padEnd(2, '0'));
  return n <= 10000 ? n : null;
}

export function assessmentParts(raw) {
  let text = String(raw ?? '').normalize('NFKC').trim()
    .replace(/^(?:分散考核|集中考核|考核方式|成绩构成)\s*:\s*/, '');
  const parts = [], seen = new Set();
  // Read complete expressions only: a trailing hurdle or missing weight changes the answer.
  while (text) {
    const token = /^([\p{L}]{1,15})\s*:?\s*(\d{1,3}(?:\.\d{1,2})?)\s*%/u.exec(text);
    if (!token) return [];
    const label = token[1];
    const weight = hundredths(token[2]);
    if (seen.has(label) || !weight) return [];
    seen.add(label);
    parts.push({ label, weight });
    text = text.slice(token[0].length).trimStart();
    if (text && /^[+,、;，；]/u.test(text)) {
      text = text.slice(1).trimStart();
      if (!text) return [];
    }
  }
  return parts.reduce((sum, p) => sum + p.weight, 0) === 10000 ? parts : [];
}

export function weightedTotal(parts, values) {
  if (!parts.length) return null;
  let numerator = 0;
  for (const { label, weight } of parts) {
    const score = hundredths(values[label]);
    if (score === null) return null;
    numerator += score * weight;
  }
  return numerator / 1000000;
}

export function targetScore(parts, values, target, unknownLabel) {
  const goal = hundredths(target);
  const unknown = parts.find(p => p.label === unknownLabel);
  if (goal === null || !unknown || !unknown.weight) return null;
  let need = goal * 10000;
  for (const { label, weight } of parts) {
    if (label === unknownLabel) continue;
    const score = hundredths(values[label]);
    if (score === null) return null;
    need -= score * weight;
  }
  return Math.max(0, Math.ceil(need / (unknown.weight * 100)));
}

export function manualTotal(value) {
  const score = hundredths(value);
  return score === null ? null : score / 100;
}

function recordKey(row) {
  return row.courseId?.trim() || row.courseName || '';
}

export function projectGpa(scores, course, total) {
  const known = scores.filter(s => !s.pending && parseScoreValue(s.score).estimated !== null);
  const actual = countedCourses(known);
  const before = actual.length ? gpaOf(actual) : null;
  if (!course || !Number.isFinite(total) || total < 0 || total > 100 ||
      !recordKey(course) || !isRequired(course.property) || !(Number(course.credit) > 0)) {
    return { before, after: null, repeated: false };
  }
  const repeated = known.some(s => recordKey(s) === recordKey(course));
  const scenario = { ...course, score: total, passed: total >= 60, pending: false };
  return { before, after: gpaOf(countedCourses([...known, scenario])), repeated };
}
