// Run after the Web grade-forecast feature is present as well as the native parity fixture.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { assessmentParts, manualTotal, weightedTotal, targetScore, projectGpa } from '../src/services/academic/gradeForecast.js';
const fixture=JSON.parse(readFileSync(new URL('../../shared/grade-forecast-vectors.json',import.meta.url),'utf8'));
for(const row of fixture.assessments){
  const parts=assessmentParts(row.raw);
  assert.deepEqual(parts.map(p=>[p.label,p.weight]),row.parts,row.raw);
  assert.equal(weightedTotal(parts,row.values),row.total,row.raw);
  assert.equal(targetScore(parts,row.values,row.target,row.unknown),row.need,row.raw);
}
for(const row of fixture.manual)assert.equal(manualTotal(row.raw),row.total,row.raw);
for(const row of fixture.projection){
  const result=projectGpa(row.scores,row.course,row.total);
  for(const key of ['before','after']){
    if(row[key]===null)assert.equal(result[key],null,row.name);
    else assert.ok(Math.abs(result[key]-row[key])<1e-8,row.name);
  }
  assert.equal(result.repeated,row.repeated,row.name);
}
console.log('PASS Web shared grade-forecast 10 assessment, 7 manual, 6 projection vectors');
