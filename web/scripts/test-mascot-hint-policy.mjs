import test from 'node:test';
import assert from 'node:assert/strict';
import { parseHintPreference, chooseMascotHint, recordMascotHint, HINT_COOLDOWN_MS } from '../src/utils/mascotHintPolicy.js';
const now = 1798592400000;
const dashboard={tab:'dashboard',blocked:false};
const timetable={tab:'timetable',blocked:false,aiReady:true,hasTimetable:true};
test('invalid storage safely normalizes; discovery only on real relevant pages',()=>{
 for (const raw of ['bad json','null','[]','{"lastShownAt":"bad","seen":["bogus","appearance-v1","appearance-v1"]}']) {
  const p=parseHintPreference(raw); assert.equal(p.enabled,true); assert.equal(p.lastShownAt,0); assert.ok(p.seen.length<=1);
 }
 const p=parseHintPreference(null);
 assert.equal(chooseMascotHint(p,dashboard,now).id,'appearance-v1');
 assert.equal(chooseMascotHint(p,{...dashboard,blocked:true},now),null);
 for(const tab of ['login','settings','evaluation','exam'])assert.equal(chooseMascotHint(p,{tab},now),null);
 assert.equal(chooseMascotHint(p,{...timetable,aiReady:false},now).id,'ai-local-move-v1','功能发现不依赖已完成的 API 配置');
 assert.equal(chooseMascotHint(p,{...timetable,hasTimetable:false},now),null);
 assert.equal(chooseMascotHint(p,timetable,now).id,'ai-local-move-v1');
});
test('global interval, disabled status, seen hints, and clock rollback persist',()=>{
 const p=recordMascotHint(parseHintPreference(null),'appearance-v1',now);
 assert.equal(chooseMascotHint(p,timetable,now+HINT_COOLDOWN_MS-1),null);
 assert.equal(chooseMascotHint(p,timetable,now+HINT_COOLDOWN_MS).id,'ai-local-move-v1');
 assert.equal(chooseMascotHint(p,dashboard,now+99*HINT_COOLDOWN_MS),null);
 assert.equal(chooseMascotHint(p,timetable,now-1),null);
 assert.equal(chooseMascotHint({...p,enabled:false},timetable,now+2*HINT_COOLDOWN_MS),null);
 assert.deepEqual(recordMascotHint(p,'unknown',now),p);
});
test('triage real room gaps using the same cases as native clients',async()=>{
 const {readFile}=await import('node:fs/promises');
 const {hasExamWithoutRoom}=await import('../src/utils/examRoomReminder.js');
 const f=JSON.parse(await readFile(new URL('../../shared/parity/scenarios/exam-room-reminder.json',import.meta.url)));
 const at=Date.parse(f.now);
 for(const c of f.cases){
  const missing=hasExamWithoutRoom(c.rows,at-c.ageHours*3600_000,c.failed?'partial':'',at);
  assert.equal(missing,c.expected,c.title);
  assert.equal(chooseMascotHint(parseHintPreference(null),{...dashboard,missingRoom:missing},at)?.id,missing?'exam-room-missing-v1':'appearance-v1');
 }
});
test('only confirmed overlaps win over room hints; shared cross-platform fixtures',async()=>{
 const {readFile}=await import('node:fs/promises');
 const {upcomingExamOverlap}=await import('../src/utils/examRoomReminder.js');
 const f=JSON.parse(await readFile(new URL('../../shared/parity/scenarios/exam-overlap.json',import.meta.url)));
 const at=Date.parse(f.now);
 for(const c of f.cases){
  const overlap=upcomingExamOverlap(c.rows,at-c.ageHours*3600_000,c.failed?'partial':'',at);
  assert.equal(overlap?.text||'',c.expected,c.title);
  const hint=chooseMascotHint(parseHintPreference(null),{...dashboard,missingRoom:true,overlap},at);
  assert.equal(hint?.id,c.expected?'exam-overlap-v1':'exam-room-missing-v1');
  if(overlap) assert.equal(hint.text,overlap.text);
 }
});
