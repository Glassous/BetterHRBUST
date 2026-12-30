// Never use the device's local midnight or infer an exam from a notice.
const dayMs = 86_400_000;
const placeholders = new Set(["","-","--","—","/","待定","未定","待通知","待公布","暂无","未安排","待安排","未公布"]);
const missingRoom = value => placeholders.has(String(value ?? '').trim());
function startInHarbin(text) {
  const date = /(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})/.exec(text);
  if (!date) return null;
  const y=+date[1], m=+date[2], d=+date[3];
  const day=Date.UTC(y,m-1,d), civil=new Date(day);
  if(civil.getUTCFullYear()!==y || civil.getUTCMonth()+1!==m || civil.getUTCDate()!==d) return null;
  const t=/(\d{1,2})[:：](\d{2})\s*(?:[-–—~～]+|至|to)\s*(\d{1,2})[:：](\d{2})/.exec(text);
  const offset=t ? (Number(t[1])*60 + Number(t[2]))*60_000 : 0;
  if(t && (+t[1]>23 || +t[3]>23 || +t[2]>59 || +t[4]>59 || offset >= (+t[3]*60 + +t[4])*60_000)) return null;
  return { day, start:t ? day - 8*3_600_000 + offset : null,
    end:t ? day - 8*3_600_000 + (+t[3]*60 + +t[4])*60_000 : null };
}
export function hasExamWithoutRoom(exams,lastSyncAt,lastError,now) {
  if(!Array.isArray(exams)||!Number.isFinite(lastSyncAt)||lastSyncAt<=0||lastSyncAt>now||now-lastSyncAt>3*dayMs||String(lastError||'').trim())return false;
  const today=Math.floor((now+8*3_600_000)/dayMs)*dayMs, outstanding=new Map();
  for(const row of exams) {
    const id=String(row.courseId||'').trim(), name=String(row.courseName||'').trim();
    if(!id&&!name)continue;
    const when=startInHarbin(String(row.time||''));
    if(!when || when.day<today || when.day>today+dayMs || (when.start===null ? when.day===today : when.start<=now))continue;
    const key=JSON.stringify([id||name,when.day,when.start]);
    outstanding.set(key,(outstanding.get(key)??true)&&missingRoom(row.location));
  }
  return [...outstanding.values()].some(Boolean);
}

export function upcomingExamOverlap(exams, checkedAt, error, now) {
  if (!Array.isArray(exams) || !Number.isFinite(checkedAt) || checkedAt<=0 ||
      checkedAt>now || now-checkedAt>3*dayMs || String(error||'').trim()) return null;
  const today=Math.floor((now+8*3_600_000)/dayMs)*dayMs;
  const spans=[];
  for (const row of exams) {
    const name=String(row.courseName||'').trim(), id=String(row.courseId||'').trim();
    const span=startInHarbin(String(row.time||''));
    if (name && span?.start!=null && span.day>=today && span.day<today+7*dayMs && span.end>now)
      spans.push({...span, name, id});
  }
  const cmp=(a,b)=>a<b?-1:a>b?1:0;
  spans.sort((a,b)=>a.start-b.start || cmp(a.id,b.id) || cmp(a.name,b.name));
  for (let j=1;j<spans.length;j++) {
    const b=spans[j]; if (b.start<=now) continue;
    for (let i=0;i<j;i++) {
      const a=spans[i];
      if (a.end<=b.start || a.name===b.name || (a.id && a.id===b.id)) continue;
      const start=new Date(b.start+8*3_600_000), end=new Date(Math.min(a.end,b.end)+8*3_600_000);
      return {first:a.name, second:b.name,
        text:a.name+'、'+b.name+'：'+(start.getUTCMonth()+1)+'月'+start.getUTCDate()+'日 '+start.toISOString().slice(11,16)+'–'+end.toISOString().slice(11,16)+' 重叠'};
    }
  }
  return null;
}
