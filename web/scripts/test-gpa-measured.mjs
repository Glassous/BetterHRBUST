import assert from 'node:assert/strict';
import test from 'node:test';
import { buildAcademicStats, countedCourses, dedupeScores, gpaOf, hasCredits, semesterGpaSeries } from '../src/services/academic/stats.js';

const row = (id, score, year='2026', term='秋', credit=2, pending=false, property='必修') => ({
  courseId:id, courseName:id, score, year, term, credit, pending, property, passed:!pending && (Number(score)>=60 || ['及格','优秀','免修'].includes(score))
});
test('没有任何已出分的学期不生成点；真实零分和不通过生成 0', () => {
  const pending = row('待出分','', '2026','秋',2,true);
  assert.equal(hasCredits([pending]),false);
  assert.equal(buildAcademicStats([pending]).gpaAvailable,false);
  assert.deepEqual(semesterGpaSeries([pending]),[]);
  for (const score of ['0','不及格','不合格','不通过']) {
    const zero = row('不及格课',score,'2026','春');
    assert.equal(buildAcademicStats([zero]).gpaAvailable,true);
    assert.deepEqual(semesterGpaSeries([pending,zero]),[{label:'2026 春',gpa:0,count:1,credits:2}]);
  }
});
test('待出分和免修不作为零绩点，异常数字或未知文字也不参与', () => {
  const scores = [row('已出分','90','2025','秋',3), row('待出分','', '2025','秋',10,true),
    row('免修','免修','2025','秋',3), row('非可用结果','constructor'), row('异常','101'),row('任选', '0','2025','秋',8,false,'任选'),row('无学分','0','2025','秋',0)];
  const stats=buildAcademicStats(scores);
  assert.equal(stats.gpa,4);
  assert.equal(stats.gradedCourseCount,1);
  assert.equal(stats.gradedCredits,3);
  assert.equal(stats.excellentRate,100);
  assert.deepEqual(semesterGpaSeries(scores),[{label:'2025 秋',gpa:4,count:1,credits:3}]);
  assert.equal(gpaOf(countedCourses(scores)),4);
});
test('未出分的重修记录不会吞掉已存在的真实 0，顺序无关', () => {
  const blank=row('R','', '2026','秋',3,true), zero=row('R','0','2026','春',3);
  for (const records of [[blank,zero],[zero,blank]]) {
    const best=dedupeScores(records)[0];
    assert.equal(best.score,'0');
    assert.equal(best.recordCount,2);
    assert.equal(best.isRetake,true);
    assert.equal(buildAcademicStats(records).failedCount,1);
    assert.deepEqual(semesterGpaSeries(records),[{label:'2026 春',gpa:0,count:1,credits:3}]);
  }
  const pass=row('R','85','2026','秋',3);
  assert.equal(buildAcademicStats([zero,pass]).gpa,3.5);
});
test('期末未出分的示例不会挤掉之前第六个有有效成绩的学期', () => {
  const series=semesterGpaSeries([
    ...Array.from({length:7},(_,i)=>row('C'+i,'60',String(2019+i))),
    row('defer','缓考','2026','秋',20,true)
  ]);
  assert.equal(series.length,6);
  assert.equal(series[0].label,'2020 秋');
  assert.equal(series.at(-1).label,'2025 秋');
});
