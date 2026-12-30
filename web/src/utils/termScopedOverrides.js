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


// Capture the original owner before a new login replaces the old profile.
export function legacyOverrideOwner(account,sid) {
  const fields=[account,sid].map(v=>String(v??'').trim());
  return fields.every(Boolean) ? JSON.stringify(fields) : '';
}
export function ownerForOverlayScope(scope) {
  try {
    const fields=JSON.parse(scope);
    return Array.isArray(fields)&&fields.length===4 ? legacyOverrideOwner(fields[0],fields[1]) : '';
  } catch { return ''; }
}
export function pendingLegacyOverrides(records,scope,owner) {
  return owner&&owner===ownerForOverlayScope(scope) ? records.filter(r=>!r.academicScope) : [];
}
export function adoptOneLegacyOverride(records,id,scope,owner) {
  if(!owner||owner!==ownerForOverlayScope(scope)||records.some(r=>r.id===id&&r.academicScope===scope)) return null;
  const indexes=records.map((r,i)=>r.id===id&&!r.academicScope?i:-1).filter(i=>i>=0);
  if(indexes.length!==1) return null;
  return records.map((r,i)=>i===indexes[0]?{...r,academicScope:scope}:r);
}
