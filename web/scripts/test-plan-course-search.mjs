import {readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import test from 'node:test';
import {searchPlanCourses} from '../src/utils/planCourseSearch.js';
const sample=JSON.parse(readFileSync(new URL('../../shared/parity/scenarios/plan-search.json',import.meta.url)));
for (const {keyword,rows} of sample.cases) test('培养方案搜索 '+JSON.stringify(keyword),()=>{
 const before=JSON.stringify(sample.groups);
 const result=Object.fromEntries(searchPlanCourses(sample.groups,keyword).map(({group,courses})=>[group.id,courses.map(x=>x.code)]));
 assert.deepEqual(result,rows);assert.equal(JSON.stringify(sample.groups),before);
});
