import assert from 'node:assert/strict';
import test from 'node:test';
import { assessmentParts, manualTotal, projectGpa, targetScore, weightedTotal } from '../src/services/academic/gradeForecast.js';

const parts = assessmentParts('分散考核：平时２０％ ＋ 期末６０％ ＋ 实验２０％');
const course = { courseId: 'S', courseName: '软件测试', property: '必修', credit: 2 };
const prior = { ...course, courseId: 'B', score: '70', passed: true, credit: 3 };
const vals = { 平时: 90, 实验: 80 };
test('解析完整全角/小数占比，遇未知条款不猜测', () => {
  assert.deepEqual(parts.map(p => [p.label,p.weight]), [['平时',2000],['期末',6000],['实验',2000]]);
  assert.deepEqual(assessmentParts('平时:12.5%、期末:87.5%').map(p => p.weight), [1250,8750]);
  for (const raw of ['', '考试', '平时20%', '平时50%期末60%', '平时50% 平时50%', '平时40%、期末60%（期末必须及格）', '平时20%期末80%+', '平时0%期末100%']) {
    assert.deepEqual(assessmentParts(raw), []);
  }
});
test('空白不是零，超范围不是成绩', () => {
  for (const invalid of [null, undefined, '', '   ', '免修', -1, 100.01, '3.141', '9e1']) assert.equal(manualTotal(invalid), null);
  assert.equal(manualTotal('0'), 0);
  assert.equal(manualTotal('99.25'), 99.25);
  assert.equal(weightedTotal(parts, vals), null);
  assert.equal(weightedTotal(parts, { ...vals, 期末: 0 }), 34);
  assert.equal(weightedTotal(parts, { ...vals, 期末: 77 }), 80.2);
});
test('可达目标、临界整数、不可达目标及目标为零', () => {
  assert.equal(targetScore(parts, vals, 80, '期末'), 77);
  assert.equal(targetScore(parts, { ...vals, 期末: 4 }, 80, '期末'), 77);
  assert.equal(targetScore(parts, { ...vals, 实验: '' }, 80, '期末'), null);
  assert.equal(targetScore(parts, vals, 34, '期末'), 0);
  assert.equal(targetScore(parts, vals, 0, '期末'), 0);
  assert.equal(targetScore(parts, vals, 100, '期末'), 110);
  assert.equal(targetScore(assessmentParts('平时80.25%+期末19.75%'), { 平时: 60 }, 60, '期末'), 60);
});
test('必修学分加权；不写成绩，不交叉合并同名不同课号', () => {
  const known = Object.freeze([Object.freeze(prior)]);
  const p = projectGpa(known, course, 80.2);
  assert.equal(p.before, 2);
  assert.equal(p.after.toFixed(2), '2.41');
  assert.equal(p.repeated, false);
  assert.equal(known.length, 1);
  for (const skipped of [{...course, property:'任选'}, {...course, property:''}, {...course, credit:0}]) {
    assert.deepEqual(projectGpa(known, skipped, 95), { before: 2, after: null, repeated: false });
  }
  assert.equal(projectGpa(known, course, null).after, null);
});
test('重修择优不重复加权，保留不合格及真实零；未知不作挂科', () => {
  for (const score of ['0','不合格']) {
    const rows = [{...course, score:'', pending:true, passed:false}, {...course, score, passed:false}, prior];
    const p = projectGpa(rows, course, 60);
    assert.equal(p.before, 1.2);
    assert.equal(p.after, 1.6);
    assert.equal(p.repeated, true);
  }
  const pass = [prior, {...course, score:'优秀', passed:true}];
  assert.equal(projectGpa(pass, course, 59).after, 3);
  assert.equal(projectGpa([{...course, score:'缓考', pending:true}], course, 0).before, null);
  assert.equal(projectGpa([], course, 0).after, 0);
});
test('与逐个枚举0至100的反算结果交叉验证', () => {
  const split = assessmentParts('报告33.33%+期末66.67%');
  for (let a = 0; a <= 100; a += 4) for (let goal = 0; goal <= 100; ++goal) {
    const needed = targetScore(split, {报告:a}, goal, '期末');
    const first = Array.from({length:101}, (_, x) => x).find(x => a * 3333 + x * 6667 >= goal * 10000);
    if (first === undefined) assert.ok(needed > 100);
    else assert.equal(needed, first);
  }
});
