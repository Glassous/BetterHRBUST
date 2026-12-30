import assert from 'node:assert/strict';
import test from 'node:test';
import {resolveNoticeScope,cacheNoticeWeek,findNoticeWeek} from '../src/utils/noticeWeekCache.js';
const period='2026 秋',date='2026-12-30',owner=JSON.stringify(['sample-a','10']);
const a=resolveNoticeScope(null,'sample-a','10','2026','1',period);
const b=resolveNoticeScope(null,'sample-a','10','2026','2',period);
test('按账号、内部ID、学期、校历期间隔离，重开可取同一确认范围',()=>{
 const state=cacheNoticeWeek(null,a,owner,period,3,['旧学期公告'],date,1);
 assert.deepEqual(findNoticeWeek(state,a,3,date),['旧学期公告']);
 assert.equal(findNoticeWeek(state,b,3,date),null);
 assert.equal(resolveNoticeScope(state,'sample-a','10','','',period),a);
 assert.equal(resolveNoticeScope(state,'sample-b','11','','',period),'');
 assert.equal(resolveNoticeScope(state,'sample-a','10','','','2027 春'),'');
 assert.equal(resolveNoticeScope(state,'sample-a','10','2026','',period),'');
 assert.equal(findNoticeWeek(state,a,3,'2026-12-31'),null);
 assert.deepEqual(findNoticeWeek(state,a,3),['旧学期公告']);
});
test('不同周并发结果都保留，迟到旧请求不覆盖较新的同周数据，明确空公告可以命中',()=>{
 let state=cacheNoticeWeek(null,a,owner,period,5,['第五周'],date,2);
 state=cacheNoticeWeek(state,a,owner,period,3,['第三周'],date,1);
 assert.deepEqual(findNoticeWeek(state,a,5,date),['第五周']);
 assert.deepEqual(findNoticeWeek(state,a,3,date),['第三周']);
 state=cacheNoticeWeek(state,a,owner,period,3,[],date,4);
 assert.deepEqual(findNoticeWeek(state,a,3,date),[]);
 assert.equal(cacheNoticeWeek(state,a,owner,period,3,['迟到'],date,3),state);
});
