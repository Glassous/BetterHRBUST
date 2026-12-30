import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync } from 'node:fs';
import { buildAcademicStats, countedCourses, degreeCourses, dedupeScores, hasGradedScore, parseScoreValue, semesterGpaSeries } from '../src/services/academic/stats.js';
const cases = JSON.parse(readFileSync(new URL('../../shared/grade-measured-vectors.json', import.meta.url), 'utf8'));
for (const {name, records, expected: e} of cases) test(name, () => {
  const actual = buildAcademicStats(records);
  for (const key of ['gpaAvailable','gpa','weightedAvg','gradedCourseCount','gradedCredits','excellentRate','failedCount']) assert.equal(actual[key],e[key],key);
  assert.equal(actual.degree.gpa,e.degreeGpa,'degree GPA');
  assert.deepEqual(degreeCourses(records).map(x => x.courseId),e.degreeIds,'selected degree records');
  for (const score of dedupeScores(records)) if (Object.hasOwn(e.bestScore ?? {},score.courseId)) assert.equal(score.score,e.bestScore[score.courseId]);
  const trend=semesterGpaSeries(records);
  assert.equal(trend.length,e.trend.length);
  trend.forEach((p,i) => {assert.deepEqual([p.label,p.count,p.credits],[e.trend[i].label,e.trend[i].count,e.trend[i].credits]);assert.ok(Math.abs(p.gpa-e.trend[i].gpa)<1e-8);});
  const distribution=[0,0,0,0,0];
  for (const record of countedCourses(records).filter(hasGradedScore)) {
    const score=parseScoreValue(record.score).estimated;
    distribution[score<60?0:score<70?1:score<80?2:score<90?3:4]++;
  }
  assert.deepEqual(distribution,e.distribution,'distribution');
});
