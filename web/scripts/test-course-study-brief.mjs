import assert from 'node:assert/strict';
import { test } from 'node:test';
import { upcomingExamByCourse } from '../src/utils/courseStudyBrief.js';

const courses = [{ id:'A', name:'数据库' }, { id:'B', name:'数据库' }, { id:'C', name:'离散数学' }];
const noon = Date.parse('2027-01-05T12:00:00+08:00');
const before = '2027-01-05 08:10--09:50';
const during = '2027-01-05 11:10--12:40';
const after = '2027-01-05 15:30--17:10';
const row = (courseId, courseName, time) => ({courseId, courseName, time});
const index = (...exams) => upcomingExamByCourse(courses, exams, noon);

test('pending and finished records do not displace a known ongoing or future time', () => {
  const map = index(row('A','数据库','待定'), row('A','数据库',before), row('A','数据库',after), row('A','数据库',during));
  assert.equal(map.get('A').status,'ongoing');
  assert.equal(map.get('A').exam.time, during);
  assert.equal(index(row('A','数据库',before)).has('A'), false);
});
test('ignores the wrong course code and only falls back to a unique full name', () => {
  const map = index(row('Q','数据库',after),row('','数据库','待定'),row('','离散数学',after),row('A','别名',during));
  assert.equal(map.get('A').status,'ongoing');
  assert.equal(map.get('B').status,'ambiguous');
  assert.equal(map.get('C').status,'next');
  assert.equal(index(row('Q','离散数学',after), row('','离散',after)).size,0);
});
test('undated, date-only, and past remain distinct', () => {
  assert.equal(index(row('C','离散数学','地点待定')).get('C').status,'undated');
  assert.equal(index(row('C','离散数学','2027-01-05')).get('C').dateOnly,true);
  assert.equal(upcomingExamByCourse(courses,[row('C','离散数学','2027-01-05')],Date.parse('2027-01-06T00:00:00+08:00')).size,0);
  assert.equal(upcomingExamByCourse(courses,[row('C','离散数学',after)],Date.parse('2027-01-05T17:10:00+08:00')).size,0);
});

test('equal times with conflicting rooms cannot name just one as the exam room', () => {
  const a = {...row('A','数据库',after),location:'A101'};
  assert.equal(index(a,{...a,location:'B203'}).get('A').roomConflict,true);
  assert.ok(!index(a,{...a}).get('A').roomConflict);
});


test('shared cross-client examination decisions', async () => {
  const { readFile } = await import('node:fs/promises');
  const f = JSON.parse(await readFile(new URL('../../shared/parity/scenarios/course-study-brief.json',import.meta.url), 'utf8'));
  const values=upcomingExamByCourse(f.courses.map(([id,name])=>({id,name})), f.exams, Date.parse(f.now));
  for (const [id, expected] of Object.entries(f.expected)) {
    const v=values.get(id);
    assert.deepEqual([v?.status ?? 'none',!!v?.dateOnly,!!v?.roomConflict],expected,id);
  }
});
