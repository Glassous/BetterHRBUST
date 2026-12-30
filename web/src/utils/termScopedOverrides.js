// One record per term, local edits are not a part of the official timetable cache.
export function termScope(studentNumber, studentId, year, term) {
  const fields = [studentNumber,studentId,year,term].map(v=>String(v??'').trim());
  return fields.every(Boolean) ? JSON.stringify(fields) : '';
}
export function getOverlayScope(verified, account, sid, year, term, calendarLabel, today) {
  if (!verified || !account || !sid || verified.account !== account || verified.sid !== sid) return '';
  // A new calendar period invalidates a locally remembered term, even when the app was left open.
  if (verified.calendarLabel ? verified.calendarLabel !== calendarLabel : verified.date !== today) return '';
  // A fresh context may be partial or describe another term. Never silently inherit the old scope.
  if (year || term) return termScope(account,sid,year,term) === verified.scope ? verified.scope : '';
  return verified.scope;
}
export function recordForScope(raw, normalizer) {
  return { ...normalizer(raw), academicScope: typeof raw?.academicScope === 'string' ? raw.academicScope : '' };
}
export function visibleOverrides(records, scope) {
  return scope ? records.filter(record=>record.academicScope===scope) : [];
}
export function replaceScopedOverride(records, entry, scope) {
  if (!scope) return records;
  const index=records.findIndex(record=>record.academicScope===scope && record.id===entry.id);
  const next={...entry,academicScope:scope};
  if(index<0) return [...records,next];
  return records.map((r,i)=>i===index?{...next,createdAt:r.createdAt||next.createdAt}:r);
}
export function removeScopedOverride(records,id,scope) {
  return scope ? records.filter(r=>!(r.academicScope===scope&&r.id===id)) : records;
}
