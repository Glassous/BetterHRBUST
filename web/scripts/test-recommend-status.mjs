import test from 'node:test';
import assert from 'node:assert/strict';
import { buildAcademicStats } from '../src/services/academic/stats.js';

const profile={college:'计算机科学与技术学院',grade:'2024级',studentType:'普通本科'};
const r=(name, property='必修', score='80', extra={})=>({courseId:name,courseName:name,property,score,credit:2,year:'2026',term:'秋',passed:Number(score)>=60,pending:false,...extra});
const status=(records,p=profile)=>buildAcademicStats(records,{profile:p}).recommend;
test('只对细则明确涵盖的学籍启用，其他学院、旧年级或未知学籍不判符合',()=>{
  const courses=[r('必修')];
  assert.equal(status(courses).status,'met');
  assert.equal(status(courses).policy.date,'2026-10-26');
  assert.equal(status(courses).policy.reference,'https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm');
  for(const p of [{...profile,grade:'2023级'},{...profile,college:'机械动力工程学院'},{...profile,grade:''},{...profile,studentType:'研究生'},{}]) {
    const actual=status(courses,p);
    assert.equal(actual.policy,null);assert.equal(actual.status,'rule-unknown');assert.equal(actual.qualified,null);
    assert.equal(actual.allPassed,true);
  }
});
test('必修与限选须合格，任选不合格不影响合格检查但计入补考重修课数',()=>{
  assert.equal(status([r('必修','必修','50')]).failedCount,1);
  const limit=status([r('必修'),r('限选','限选','55')]);
  assert.equal(limit.allPassed,false);assert.equal(limit.status,'unmet');
  const elective=status([r('必修'),r('任选','任选','50')]);
  assert.equal(elective.allPassed,true);assert.equal(elective.retakeCount,1);
  assert.equal(elective.status,'met');
  // 全局的 GPA 仍然只按原有必修学分统计。
  assert.equal(buildAcademicStats([r('必修'),r('限选','限选','0'),r('任选','任选','0')],{profile}).gpa,3);
  assert.equal(status([r('无学分必修','必修','50',{credit:0})]).failedCount,1);
});
test('空记录、必修/限选待出分、任选待出分和属性未知均不是最终通过',()=>{
  for(const property of ['必修','限选','任选']) {
    const actual=status([r('已出分'),r('待出分',property,'',{pending:true,passed:false})]);
    assert.equal(actual.status,'pending');assert.equal(actual.qualified,null);
    assert.equal(actual.pendingCount,1);
  }
  assert.equal(status([]).qualified,null);
  assert.equal(status([r('仅任选','任选')]).qualified,null);
  const unknown=status([r('已出分'),r('模糊属性','选修')]);
  assert.equal(unknown.unknownCount,1);assert.equal(unknown.status,'pending');
  const fail=status([r('挂科','必修','55'),r('待出分','必修','',{pending:true,passed:false})]);
  assert.equal(fail.status,'unmet');assert.equal(fail.failedCount,1);
});
test('补考重修按不同课程号，含不及格任选且不重复累加；超限是已知不符合',()=>{
  const a=r('A','必修','80',{examType:'重修'});
  const b=r('B','任选','50',{examType:'补考',term:'春'});
  const bPassed=r('B','任选','80',{examType:'补考'});
  const c=r('C','限选','70',{examType:'重修'});
  assert.equal(status([a,b,bPassed]).retakeCount,2);
  assert.equal(status([a,b,bPassed]).status,'met');
  const bad=status([a,b,bPassed,c,r('待出分','必修','',{pending:true,passed:false})]);
  assert.equal(bad.retakeCount,3);
  assert.equal(bad.retakeWithinLimit,false);
  assert.equal(bad.qualified,false);
});
