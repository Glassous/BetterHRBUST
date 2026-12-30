// 猫咖按课程名称（不是教务课程编号）筛选公开目录，类型对应站内的资料标签。
const COMMUNITY_CATALOG = 'https://hrbustnekohub.vodyanitsa.top/#/?';
const TYPES = ['历年真题', '学长笔记', '实验报告'];

export function communityLinks(course) {
  const name = course?.name?.trim();
  if (!name) return [];
  return ['', ...TYPES].map(tag => {
    const query = new URLSearchParams({ course: name });
    if (tag) query.set('tag', tag);
    return { label: tag || '全部资料', href: COMMUNITY_CATALOG + query };
  });
}

const normalize = value => String(value ?? '').normalize('NFKC').trim().replace(/\s+/g, ' ').toLowerCase();

// 公开目录没有统一的课程字段。只认独立编号、完整标题或书名号里的全名，
// 不把“大学物理实验”的通知推给“大学物理”，也不把 C++ 当成 C。
export function matchSchoolMaterials(course, items) {
  const name = normalize(course?.name);
  const code = normalize(course?.id);
  // 连字符和下划线可能是编号的一部分，不能把 CX201-2 误认成 CX201。
  const escaped = code.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const codeBoundary = code.length >= 3 ? new RegExp('(?:^|[^\\p{L}\\p{N}_-])' + escaped + '(?![\\p{L}\\p{N}_-])', 'u') : null;
  return items.filter(item => [item.title, ...(item.attachments || []).map(file => file.title)].some(title => {
    const text = normalize(title).replace(/\.(?:docx?|xlsx?|pptx?|pdf|zip|rar|7z)$/, '');
    if (codeBoundary?.test(text)) return true;
    if (!name) return false;
    return text === name || [...text.matchAll(/《([^《》]+)》/g)].some(match => match[1].trim() === name);
  }));
}
