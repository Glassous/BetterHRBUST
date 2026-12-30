import {readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import test from 'node:test';
import {termProgressOn, snapshotAt} from '../src/utils/teachingProcess.js';
const {weeks,cases} = JSON.parse(readFileSync(new URL('../../shared/parity/scenarios/process-term.json', import.meta.url)));
for (const {day,phase,week} of cases) test(day,()=>assert.deepEqual(termProgressOn(weeks,new Date(day+'T12:00:00')), {phase,week}));
test('缺失周不是正常教学，和原表明确的空格区分',()=>{
    assert.deepEqual(termProgressOn([],new Date()),{phase:'unknown',week:null});
    const r=snapshotAt([{patternIndex:0},{patternIndex:1}],['|：|','|：'],2);
    assert.equal(r.length,1);assert.equal(r[0].group,'idle');assert.equal(r[0].count,1);
});
