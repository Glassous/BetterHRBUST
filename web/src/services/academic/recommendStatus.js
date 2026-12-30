// 此细则适用计算机科学与技术学院自2024级开始的本科生，不自动推广到其他学院。
const CS_POLICY = Object.freeze({
  id: 'hrbust-cs-2024',
  title: '计算机学院 · 2024级起',
  date: '2026-10-26',
  reference: 'https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm'
});

export function recommendPolicyFor(profile = {}) {
  const college = String(profile?.college ?? '').trim();
  const grade = /^(\d{4})\s*级?$/.exec(String(profile?.grade ?? '').trim());
  const type = String(profile?.studentType ?? '').trim();
  return college === '计算机科学与技术学院' && grade && Number(grade[1]) >= 2024 &&
    type.includes('本科') && !type.includes('非本科') && !type.includes('研究生') ? CS_POLICY : null;
}

function keyOf(row) {
  return row.courseId?.trim() || row.courseName || '';
}

// 仅使用教务明确给出的属性，模糊的“选修”不能代替任选/限选。
function csCourseType(row) {
  const property = String(row.property ?? '').trim();
  if (property.includes('必修')) return 'required';
  if (property.includes('限选')) return 'limited';
  if (property.includes('任选') || property.includes('公选')) return 'elective';
  return 'unknown';
}

export function buildRecommendStatus({ scores, deduped, limit, profile, parseScoreValue }) {
  const policy = recommendPolicyFor(profile);
  const isFail = row => !row.pending && !row.passed;
  const isKnown = row => !row.pending;
  // A pending latest attempt cannot make a confirmed failing attempt disappear.
  // Retake flags come from the entire de-duplication group, not just the released row.
  const releasedByKey = new Map();
  const numericOrMissing = row => parseScoreValue(row.score).estimated ?? -Infinity;
  for (const row of scores) {
    if (!row.pending && keyOf(row)) {
      const prior = releasedByKey.get(keyOf(row));
      if (!prior || (!!row.passed !== !!prior.passed ? !!row.passed : numericOrMissing(row) > numericOrMissing(prior))) releasedByKey.set(keyOf(row), row);
    }
  }
  const confirmedDedupe = deduped.map(row => row.pending && releasedByKey.has(keyOf(row)) ?
    { ...releasedByKey.get(keyOf(row)), isRetake: row.isRetake, recordCount: row.recordCount } : row);
  const checked = policy ? confirmedDedupe.filter(row => ['required','limited'].includes(csCourseType(row))) :
    confirmedDedupe.filter(row => String(row.property || '').includes('必修') && Number(row.credit) > 0);
  const pendingCount = (policy ? confirmedDedupe : checked).filter(row => row.pending).length;
  const unknownCount = policy ? confirmedDedupe.filter(row => csCourseType(row) === 'unknown' || !String(row.courseId || '').trim()).length + scores.filter(row => !keyOf(row)).length : 0;
  const failedCount = checked.filter(isFail).length;
  const confirmedCount = checked.filter(isKnown).length;

  // 学院规则第四条：全部补考/重修课程，另计不合格的任选课，按课号去重。
  const retakes = new Set((policy ? confirmedDedupe : checked).filter(row => row.isRetake).map(keyOf));
  if (policy) {
    for (const row of scores) {
      if (csCourseType(row) === 'elective' && isFail(row)) retakes.add(keyOf(row));
    }
  }
  retakes.delete('');
  const retakeCount = retakes.size;
  const retakeWithinLimit = retakeCount <= limit;
  const allPassed = failedCount > 0 ? false :
    confirmedCount === 0 || checked.some(row => row.pending) || unknownCount > 0 ? null : true;
  // 其他学院没有核实到对应年级的细则：不报告规则已符合；仅展示通用必修记录检查。
  const qualified = !policy ? null : allPassed === false || !retakeWithinLimit ? false :
    allPassed === true && pendingCount === 0 && unknownCount === 0 ? true : null;
  const status = !policy ? 'rule-unknown' :
    qualified === false ? 'unmet' : qualified === true ? 'met' : 'pending';

  return { policy, status, allPassed, qualified, courseCount: checked.length, confirmedCount,
    failedCount, pendingCount, unknownCount, retakeCount, retakeLimit: policy ? limit : null, retakeWithinLimit: policy ? retakeWithinLimit : null };
}
