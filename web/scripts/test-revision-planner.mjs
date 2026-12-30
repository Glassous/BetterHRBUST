import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const persisted=new Map();let blocked=false;
Object.defineProperty(globalThis,'localStorage',{configurable:true,value:{
  getItem:k=>persisted.get(k)??null,setItem:(k,v)=>{if(blocked)throw Error('quota');persisted.set(k,String(v));},removeItem:k=>persisted.delete(k)
}});
const m=await import('../src/services/academic/revisionPlanner.js');
const fixtures=JSON.parse(readFileSync(new URL('../../shared/revision-planner-vectors.json',import.meta.url),'utf8'));

test('共享语言中立向量：考试先后、当日截止、每日预算、未分配分钟',()=>{
  for(const c of fixtures.cases){
    const now=Date.parse(c.now),entries=m.revisionExams(c.exams,c.courses,now);
    const plan={...m.blankRevisionPlan(),budget:c.budget};
    const r=m.allocateRevision(entries,plan,now);
    assert.deepEqual(entries.map(e=>e.name),c.expected.examNames,c.name);
    assert.deepEqual(r.days.map(d=>[d.day,d.total]),c.expected.dates,c.name);
    assert.deepEqual(r.unallocated.map(x=>[x.course,x.minutes]),c.expected.unallocated,c.name);
  }
});
test('严格日期和时刻、同日起考后排除、同名异号不误匹配',()=>{
  assert.equal(m.parseRevisionExamTime('2026-02-30 08:10-09:50'),null);
  for(const text of ['2026-12-30 25:00--26:00','2026年12月30日 10:00至09:00','2026/12/30 08:10']){
    const t=m.parseRevisionExamTime(text);assert.equal(t.day,'2026-12-30');assert.equal(t.start,null);
  }
  const now=Date.parse('2026-12-30T13:00:00+08:00');
  const ex=[{courseId:'B',courseName:'同名',time:'2026-12-30 15:00-17:00'},{courseId:'A',courseName:'已开考',time:'2026-12-30 08:00-14:00'}];
  const entries=m.revisionExams(ex,[{courseId:'x',courseName:'同名',credit:5,examWay:'不能错配'}], now);
  assert.equal(entries.length,1);assert.equal(entries[0].credit,null);assert.equal(entries[0].assessment,'');
});
test('同一学期改期保留任务；不同考试和重复行不会互相覆盖',()=>{
  const now=Date.parse('2026-12-27T10:00:00+08:00');
  const base={courseId:'A',courseName:'算法',property:'正常考试',time:'2026-12-30 10:00-12:00'};
  const a=m.revisionExams([base,base],[],now);
  assert.equal(a.length,1);
  const b=m.revisionExams([{...base,time:'2027-01-05 10:00-12:00'}],[],now);
  assert.equal(a[0].key,b[0].key);
  const c=m.revisionExams([base,{...base,time:'2027-01-05 10:00-12:00'}],[],now);
  assert.equal(new Set(c.map(e=>e.key)).size,2);
  const plan=m.updateRevisionPlan(m.blankRevisionPlan(),{type:'add',exam:a[0],title:'实际题'});
  assert.equal(m.tasksFor(plan,b[0]).at(-1).title,'实际题');
});
test('任务部分完成、重复点击保护、调整时长、删除和归档',()=>{
  const ex=m.revisionExams(fixtures.cases[0].exams,fixtures.cases[0].courses,Date.parse(fixtures.cases[0].now))[0];
  let p=m.blankRevisionPlan();
  const task=m.tasksFor(p,ex)[0];
  const action={type:'progress',exam:ex,taskId:task.id,minutes:15,expectedDone:0};
  p=m.updateRevisionPlan(p,action);
  assert.equal(m.tasksFor(p,ex)[0].done,15);
  p=m.updateRevisionPlan(p,action);
  assert.equal(m.tasksFor(p,ex)[0].done,15);
  p=m.updateRevisionPlan(p,{type:'duration',exam:ex,taskId:task.id,value:10});
  assert.equal(m.tasksFor(p,ex)[0].done,10);
  p=m.updateRevisionPlan(p,{type:'checked',exam:ex,taskId:task.id,value:false});
  assert.equal(m.tasksFor(p,ex)[0].done,0);
  for(const t of m.tasksFor(p,ex)) p=m.updateRevisionPlan(p,{type:'delete',exam:ex,taskId:t.id});
  assert.deepEqual(m.tasksFor(p,ex),[]);
});
test('账号隔离、真实写入校验、未知版本与本地配额失败',()=>{
  const ex=m.revisionExams(fixtures.cases[0].exams,fixtures.cases[0].courses,Date.parse(fixtures.cases[0].now))[0];
  const a=m.updateRevisionPlan(m.blankRevisionPlan(),{type:'add',exam:ex,title:'用户A计划'});
  assert.equal(m.saveRevisionPlan('A',a),true);
  assert.equal(m.tasksFor(m.readRevisionPlan('A').plan,ex).at(-1).title,'用户A计划');
  assert.equal(m.tasksFor(m.readRevisionPlan('B').plan,ex).length,3);
  assert.equal(m.saveRevisionPlan('',a),false);
  persisted.set(m.revisionStorageKey('C'),'{"version":8,"exams":{}}');
  assert.equal(m.readRevisionPlan('C').invalid,true);
  blocked=true;assert.equal(m.saveRevisionPlan('B',a),false);blocked=false;
});
