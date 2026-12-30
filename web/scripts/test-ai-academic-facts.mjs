import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { resolve } from 'node:path';

const store = new Map([
  ['better_hrbust_has_session','true'],
  ['better_hrbust_cached_profile',JSON.stringify({studentNumber:'SYNTHETIC-ID',internalId:'SYNTHETIC-INTERNAL'})]
]);
const originalStorage = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
const originalFetch = globalThis.fetch;
Object.defineProperty(globalThis,'localStorage',{value:{getItem:k=>store.get(k)??null,
  setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}, configurable:true});
const server = await createServer({configFile:false,resolve:{alias:{'@':resolve('src')}},
  server:{middlewareMode:true,hmr:false}, appType:'custom'});
const { buildToolset } = await server.ssrLoadModule('/src/services/ai/tools.js');
const { useAcademicData } = await server.ssrLoadModule('/src/composables/useAcademicData.js');
const data = useAcademicData();
const tools = buildToolset({sendProfile:false});
globalThis.fetch = () => { throw new Error('教务事实工具不应发送网络请求'); };

const row = (name, score, flags = {}) => ({
  courseId:name,courseName:name,score,property:'必修',credit:2,year:'2026',term:'秋',
  passed: Number(score)>=60, pending:false,...flags
});
const payload = (name, input={}) => tools.invoke(name,input).data;

test('真实 query_summary/query_scores：未出分和空成绩单不返回零绩点或推免通过',()=>{
  for(const records of [[], [row('待出分','',{pending:true,passed:false})], [row('待出分','缓考',{pending:true,passed:false})]]) {
    data.scores.value=records;
    const result=payload('query_scores');
    const summary=payload('query_summary');
    assert.equal(result.stats.gpa,null);
    assert.equal(result.stats.weightedAvg,null);
    assert.equal(result.stats.recommend.allPassed,null);
    assert.equal(result.stats.recommend.qualified,null);
    assert.equal(result.stats.degree.gpa,null);
    assert.equal(result.stats.risk.level,null);
    assert.deepEqual(summary.stats,result.stats);
    if(records.length) {
      assert.equal(result.courses[0].score,null);
      assert.equal(result.courses[0].passed,null);
      assert.equal(result.courses[0].resultStatus,'pending');
      assert.equal(payload('query_scores',{failed:true}).total,0);
    }
  }
});
test('数字零与字符串零均保留原样，不能被尚未出分的重修覆盖',()=>{
  for(const zero of [0,'0']) {
    data.scores.value=[
      row('重修课','',{pending:true,passed:false,term:'秋'}),
      row('重修课',zero,{term:'春'}),
      row('未出分课','缓考',{pending:true,passed:false})
    ];
    const r=payload('query_scores',{failed:true});
    assert.equal(r.total,1);
    assert.equal(r.courses[0].score,zero);
    assert.equal(r.courses[0].gradePoint,0);
    assert.equal(r.courses[0].resultStatus,'failed');
    assert.equal(r.courses[0].retake,true);
    assert.equal(r.stats.gpa,0);
    assert.equal(r.stats.gradedCourseCount,1);
    assert.equal(r.stats.failedCount,1);
    assert.equal(r.stats.recommend.qualified,null);
    assert.equal(r.stats.recommend.status,'rule-unknown');
  }
});
test('混合成绩的已出分 GPA、优秀率及资格待确认分开；非必修排除',()=>{
  data.scores.value=[row('已出分','90',{credit:3}),row('待出分','',{credit:10,pending:true,passed:false}),
    row('摄影','0',{credit:4,property:'任选'})];
  const before=JSON.stringify(data.scores.value);
  const r=payload('query_scores');
  assert.equal(r.stats.gpa,4);
  assert.equal(r.stats.weightedAvg,90);
  assert.equal(r.stats.excellentRate,100);
  assert.equal(r.stats.gradedCredits,3);
  assert.equal(r.stats.pendingCourseCount,1);
  assert.equal(r.stats.recommend.qualified,null);
  assert.equal(payload('query_scores',{course:'已出分'}).courses[0].gradePoint,4);
  assert.equal(payload('query_scores',{failed:true}).total,1);
  assert.equal(JSON.stringify(data.scores.value),before);
  assert.equal(tools.names.includes('query_profile'),false);
});
test('未匹配细则时只返回必修通过事实和实际补考重修门数，不推断适用上限',()=>{
  data.scores.value=[row('合格','60')];
  assert.equal(payload('query_summary').stats.recommend.allPassed,true);
  assert.equal(payload('query_summary').stats.recommend.qualified,null);
  data.scores.value=[
    ...['A','B','C'].map(name=>row(name,'80',{examType:'重修'})),
    row('待出分','',{passed:false,pending:true})
  ];
  const r=payload('query_scores').stats.recommend;
  assert.equal(r.allPassed,null);
  assert.equal(r.retakeCount,3);
  assert.equal(r.retakeWithinLimit,null);
  assert.equal(r.retakeLimit,null);
  assert.equal(r.qualified,null);
  assert.equal(r.status,'rule-unknown');
});
test('问课程考核构成时使用已有考试方式原文，和实际成绩记录不混淆', () => {
  data.currentCourses.value=[{courseId:'Q',courseName:'合成质量课甲',teacher:'示例教师',
    examWay:'分散考核：平时15%+期末65%+实验20%',credit:2,property:'必修'}];
  data.scores.value=[];
  const r=payload('query_courses',{query:'合成质量'});
  assert.equal(r.total,1);
  assert.equal(r.courses[0].examWay,'分散考核：平时15%+期末65%+实验20%');
  assert.equal(payload('query_scores',{course:'合成质量'}).total,0);
  const desc=tools.definitions.find(d=>d.function.name==='query_courses').function.description;
  assert.match(desc,/成绩分成.*examWay/);
});
test.after(async()=>{
  globalThis.fetch=originalFetch;
  if(originalStorage) Object.defineProperty(globalThis,'localStorage',originalStorage);
  else delete globalThis.localStorage;
  await server.close();
});
