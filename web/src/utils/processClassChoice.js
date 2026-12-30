// The old device-wide record has no owner; it cannot confirm anybody's class.
const base = 'better_hrbust_process_class:v2:';
export function processClassKey({active, number, profileNumber}) {
  if (!active) return base + 'guest';
  const a = (number || '').trim(), b = (profileNumber || '').trim();
  if ((a && b && a !== b) || !(a || b)) return null;
  return base + 'user:' + (a || b);
}
export function resolveClassChoice(campuses, choice) {
  if (!choice?.name) return null;
  let result = null;
  for (const campus of campuses) {
    if (choice.campus && choice.campus !== campus.name) continue;
    for (const [name,hours,patternIndex] of campus.classes) {
      if (name !== choice.name) continue;
      if (result) return null;
      result = {name,hours,patternIndex,campus:campus.name};
    }
  }
  return result;
}
