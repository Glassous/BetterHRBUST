import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {buildAcademicStats} from '../src/services/academic/stats.js';
const cases=JSON.parse(readFileSync(new URL('../../shared/recommend-status-vectors.json',import.meta.url),'utf8'));
for(const {name,profile,records,expected} of cases) test(name,()=>{
  const stats=buildAcademicStats(records,{profile}), r=stats.recommend;
  assert.equal(r.policy?.id??null,expected.policyId,'policy');
  for(const field of ['status','qualified','allPassed','courseCount','confirmedCount','failedCount','pendingCount','unknownCount','retakeCount','retakeLimit','retakeWithinLimit','gpa']) assert.equal(r[field],expected[field],field);
  const generic=buildAcademicStats(records);assert.equal(stats.gpa,generic.gpa);assert.equal(stats.weightedAvg,generic.weightedAvg);assert.equal(stats.failedCount,generic.failedCount);
});
