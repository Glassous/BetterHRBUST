import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync } from 'node:fs';
import { officialScope, advanceOfficialJournal as advance, diffOfficialRows as diff, localScheduleNotes, officialJournalRevision, verifiedOfficialScope, schoolDateKey } from '../src/utils/officialScheduleChanges.js';

const A = officialScope('sample-a','a','2026','1');
const B = officialScope('sample-b','b','2026','1');
const term2 = officialScope('sample-a','a','2026','2');
const cell = (props = {}) => ({ courseName:'算法', courseSeq:'2', teacher:'教师甲', hoursType:'讲课',
  day:1, sectionIndex:1, weeks:'1-16周', location:'A310', ...props });
const first = (rows = [cell()]) => advance(null, A, rows);
const changes = journal => diff(journal.reference, journal.latest);

test('首次同步只建基线，切换账号、学期或恢复损坏缓存不生成新课通知', () => {
  const j = first();
  for (const scope of [A,B,term2]) assert.deepEqual(changes(advance(scope === A ? null : j, scope, [cell()])), []);
  assert.deepEqual(changes(advance({version:1, scope:A, reference:[null],latest:[]}, A, [cell()])), []);
  assert.equal(advance(j, officialScope('sample-a','a','','1'), []), j);
});
test('忽略无效行，不把缺损数据当作撤课；完整空表可以撤课', () => {
  const j=first();
  for (const bad of [null, [null], [cell({day:8})], [cell({sectionIndex:0})], [cell({courseName:''})]]) assert.equal(advance(j,A,bad),j);
  assert.equal(changes(advance(j,A,[]))[0].label,'移出课表');
  assert.equal(changes(advance(first([]),A,[cell()]))[0].label,'新增排课');
});
test('响应行顺序或格子 ID 改变不产生通知，重复行按条数比较', () => {
  const a=cell(), b=cell({courseName:'数据库'}), j=first([a,a,b]);
  assert.equal(advance(j,A,[b,{...a, id:'1-999'},a]),j);
  assert.deepEqual(changes(advance(j,A,[b,a])).map(x=>x.label),['移出课表']);
});
test('同名不同课不串；教室和日、节、周次都保留前后值', () => {
  const other=cell({courseSeq:'9',location:'B101'}), after=cell({day:2,sectionIndex:3,weeks:'2-10周',location:'C104'});
  const xs=changes(advance(first([cell(),other]),A,[other,after]));
  assert.equal(xs.length,1); assert.equal(xs[0].label,'时间调整、教室调整'); assert.equal(xs[0].before.location,'A310'); assert.equal(xs[0].after.weeks,'2-10周');
  const different=changes(advance(first(),A,[cell({courseSeq:'3'})]));
  assert.deepEqual(different.map(x=>x.label),['移出课表','新增排课']);
});
test('相同教学班多时段先配原位，多个不确定的移动不强配', () => {
  const src=[cell(),cell({day:2})], moved=[cell({location:'B101'}),cell({day:4})];
  assert.deepEqual(changes(advance(first(src),A,moved)).map(x=>x.label),['教室调整','时间调整']);
  const ambiguous=changes(advance(first(src),A,[cell({day:3}),cell({day:4})]));
  assert.equal(ambiguous.length,4); assert.ok(ambiguous.every(x=>!x.before||!x.after));
  const alone=cell({courseSeq:'',teacher:''}); assert.equal(changes(advance(first([alone]),A,[{...alone,day:2}])).length,2);
});
test('未读间多轮更新累计、重复同步保留已读状态，确认后的下一次使用新基线', () => {
  const j=advance(first(),A,[cell({day:2})]); const j2=advance(j,A,[cell({day:3,location:'B'})]);
  assert.equal(changes(j2)[0].before.day,1); assert.equal(changes(j2)[0].after.day,3);
  const read={...j2,read:true}; assert.equal(advance(read,A,[cell({day:3,location:'B'})]),read);
  const j3=advance(read,A,[cell({day:4,location:'B'})]); assert.equal(changes(j3)[0].before.day,3);
  assert.deepEqual(changes(advance(j,A,[cell()])),[]);
});
test('本地调课、停课只提示对应周次和来源；不匹配同名其他课程且不改动覆盖记录', () => {
  const change=changes(advance(first([cell({weeks:'1-16周(单)'})]),A,[]))[0];
  const base={week:3,targetWeek:4,targetDay:2,targetCombineSection:3,location:'B101',
    sourceMatch:{courseName:'算法',courseSeq:'2',originTeacher:'教师甲',originDay:1,originCombineSection:1,originLocation:'A310'}};
  const moves=[base,{...base,week:2},{...base,sourceMatch:{...base.sourceMatch,courseSeq:'7'}}]; const before=JSON.stringify(moves);
  const notes=localScheduleNotes(change,moves,[base]); assert.equal(notes.length,2); assert.match(notes[0],/第4周 周二第3大节.*B101/);
  assert.equal(JSON.stringify(moves),before);
});

test('校园日期与真实学期匹配；教务短学年与公历完整年是同一个范围',()=>{
  assert.equal(schoolDateKey(new Date('2027-02-28T16:30:00Z')), '2027-03-01');
  assert.equal(verifiedOfficialScope('a','id','46','2','2026 秋'),officialScope('a','id','2026','2'));
  assert.equal(verifiedOfficialScope('a','id','46','2','2027 春'),'');
  assert.equal(verifiedOfficialScope('a','id','47','1','2027 春'),officialScope('a','id','2027','1'));
  assert.equal(verifiedOfficialScope('a','id','47','3',''),'');
  assert.equal(verifiedOfficialScope('a','id','oops','2',''),'');
});
test('已读与撤销不改变版本；新快照的版本不同',()=>{
  const j=advance(first(),A,[cell({day:2})]);
  assert.equal(officialJournalRevision(j),officialJournalRevision({...j,read:true}));
  assert.notEqual(officialJournalRevision(j),officialJournalRevision(advance(j,A,[cell({day:3})])));
});
const fixture=JSON.parse(readFileSync(new URL('../../shared/testdata/official-schedule-changes.json',import.meta.url)));
for(const item of fixture.cases) test('跨端夹具：'+item.name,()=>{
  const baseline=advance(null,A,item.before);
  assert.deepEqual(changes(baseline),[]);
  assert.deepEqual(changes(advance(baseline,A,item.after)),item.expected);
});
