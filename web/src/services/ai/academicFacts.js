import { buildAcademicStats, countedCourses, degreeCourses, dedupeScores, parseScoreValue } from '../academic/stats.js';

function isMeasured(row) {
  const value = parseScoreValue(row.score).estimated;
  return !row.pending && Number.isFinite(value) && value >= 0 && value <= 100;
}

// 先保留已确认的结果，再计算已有的学分口径；未出分的占位值不能压过真实零分。
export function factsFromScores(raw) {
  const records = (raw || []).filter(Boolean).map(row => ({
    ...row,
    reportedScore: row.score ?? null,
    score: isMeasured(row) ? row.score : null,
    passed: row.pending ? false : row.passed
  })).toSorted((a, b) => Number(!!a.pending) - Number(!!b.pending));
  const deduped = dedupeScores(records);
  const required = countedCourses(records);
  const measured = required.filter(isMeasured);
  const measuredStats = buildAcademicStats(measured);
  const selectedDegree = degreeCourses(records);
  const eligibleDegree = selectedDegree.some(isMeasured);
  const degreeAllPassed = selectedDegree.some(row => !row.pending && !row.passed) ? false :
    !selectedDegree.length || selectedDegree.some(row => row.pending) ? null : true;
  const original = buildAcademicStats(records);
  const pendingCount = required.filter(row => row.pending).length;
  const confirmedCount = required.length - pendingCount;
  const gpaAvailable = measured.length > 0;
  const allPassed = original.failedCount > 0 ? false :
    confirmedCount === 0 || pendingCount > 0 ? null : true;
  const retakeWithinLimit = original.recommend.retakeWithinLimit;
  const qualification = allPassed === false || !retakeWithinLimit ? false : allPassed;
  const stats = {
    ...original,
    gpa: gpaAvailable ? measuredStats.gpa : null,
    weightedAvg: gpaAvailable ? measuredStats.weightedAvg : null,
    excellentRate: gpaAvailable ? measuredStats.excellentRate : null,
    gpaAvailable,
    gradedCourseCount: measured.length,
    gradedCredits: Number(measured.reduce((sum, row) => sum + Number(row.credit), 0).toFixed(1)),
    pendingCourseCount: pendingCount,
    degree: { ...original.degree, gpa: eligibleDegree ? original.degree.gpa : null,
      gpaAvailable: eligibleDegree, allPassed: degreeAllPassed,
      qualified: eligibleDegree ? original.degree.qualified : null },
    recommend: { ...original.recommend, gpa: gpaAvailable ? measuredStats.gpa : null,
      allPassed, qualified: qualification, pendingCourseCount: pendingCount,
      scope: '仅核对本地已有必修成绩与补考重修门数，不表示最终推免资格' },
    risk: confirmedCount === 0 ? { ...original.risk, level: null, label: '暂无已确认成绩',
      description: '尚无已确认的必修成绩，不能判断累计挂科风险' } : original.risk
  };
  // 历史兼容常量并非学校当前提前毕业政策，不将其作为教务事实交给模型。
  delete stats.earlyGraduation;
  const courses = deduped.map(row => ({
    ...row,
    score: row.pending || row.reportedScore === null || String(row.reportedScore).trim() === '' ? null : row.reportedScore,
    passed: row.pending ? null : !!row.passed,
    gradePoint: isMeasured(row) ? parseScoreValue(row.score).gradePoint : null,
    resultStatus: row.pending ? 'pending' : row.passed ? 'passed' : 'failed'
  }));
  return { stats, courses };
}
