// Match metadata on the group first, then individual course rows. Keep the
// original group for its requirements: a search result isn't a smaller degree.
export function searchPlanCourses(groups = [], keyword = '') {
  const q = String(keyword ?? '').trim().toLowerCase();
  const matches = value => String(value ?? '').toLowerCase().includes(q);
  return groups.flatMap(group => {
    const courses = Array.isArray(group.courses) ? group.courses : [];
    if (!q || matches(group.name) || matches(group.property)) return [{ group, courses }];
    const rows = courses.filter(c => matches(c.code) || matches(c.name));
    return rows.length ? [{ group, courses: rows }] : [];
  });
}
