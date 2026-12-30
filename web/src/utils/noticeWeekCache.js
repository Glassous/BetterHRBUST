function text(value){return String(value??'').trim();}

// Known calendar period survives offline reopening. Outside published calendar data,
// only a cache verified on the same date can be reused.
export function resolveNoticeScope(state, account, sid, year, term, period) {
  const owner=[account,sid].map(text);
  if (!owner.every(Boolean) || !period) return '';
  if (year || term) return year && term ? JSON.stringify([...owner,text(year),text(term),period]) : '';
  if (state?.owner!==JSON.stringify(owner) || state?.period!==period) return '';
  try {
    const [a,id,y,t,p]=JSON.parse(state.scope);
    return a===owner[0] && id===owner[1] && y && t && p===period ? state.scope : '';
  } catch { return ''; }
}

export function cacheNoticeWeek(state, scope, owner, period, week, items, date, sequence) {
  if (!scope) return state;
  const weeks = state?.scope===scope ? state.weeks || {} : {};
  const entry = weeks[week];
  if (entry && entry.date===date && entry.sequence>sequence) return state;
  return {scope,owner,period,weeks:{...weeks,[week]:{items,date,sequence}}};
}

export function findNoticeWeek(state, scope, week, date) {
  if (!scope || state?.scope!==scope) return null;
  const entry=state.weeks?.[week];
  return entry && (!date || entry.date===date) && Array.isArray(entry.items) ? entry.items : null;
}
