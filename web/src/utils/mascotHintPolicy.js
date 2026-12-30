// Local, deterministic feature discovery: never infer dates from unstructured notices.
export const HINT_STORAGE_KEY = 'better_hrbust_mascot_hints_v1';
export const HINT_COOLDOWN_MS = 24 * 60 * 60 * 1000;
export const HINTS = [
  {
    id:'exam-overlap-v1', tab:'dashboard', route:'exam', needsOverlap:true,
    text:'有两场考试时间重叠。', action:'核对考试日程'
  },
  {
    id: 'exam-room-missing-v1', tab: 'dashboard', route: 'exam', needsMissingRoom: true,
    text: '今明两天有场考试，日程里还没写考场。出发前记得再看一眼。',
    action: '看考试日程'
  },
  {
    id: 'appearance-v1', tab: 'dashboard', route: 'settings',
    text: '你知道吗？设置里可以自己换外观哦！',
    action: '去设置'
  },
  {
    id: 'ai-local-move-v1', tab: 'timetable', route: 'ai', requiresTimetable: true,
    text: '有调课需求？点我打开 AI，配置好后可生成调课方案，确认才生效。',
    action: '打开 AI'
  }
];
const ids = new Set(HINTS.map(hint => hint.id));

export function parseHintPreference(raw) {
  let data;
  try { data = JSON.parse(raw || '{}'); } catch { data = {}; }
  if (!data || typeof data !== 'object') data = {};
  const at = Number(data.lastShownAt);
  return {
    enabled: data.enabled !== false,
    lastShownAt: Number.isFinite(at) && at > 0 ? at : 0,
    seen: Array.isArray(data.seen) ? [...new Set(data.seen.filter(id => ids.has(id)))] : []
  };
}

export function chooseMascotHint(preference, context, now) {
  if (!preference.enabled || context.blocked) return null;
  if (preference.lastShownAt && now - preference.lastShownAt < HINT_COOLDOWN_MS) return null;
  const selected = HINTS.find(hint =>
    hint.tab === context.tab && !preference.seen.includes(hint.id)
    && (!hint.requiresTimetable || context.hasTimetable)
    && (!hint.needsMissingRoom || context.missingRoom)
    && (!hint.needsOverlap || context.overlap)
  ) || null;
  return selected?.needsOverlap ? { ...selected, text:context.overlap.text } : selected;
}

export function recordMascotHint(preference, id, now) {
  if (!ids.has(id)) return preference;
  return { ...preference, lastShownAt: now, seen: [...new Set([...preference.seen, id])] };
}
