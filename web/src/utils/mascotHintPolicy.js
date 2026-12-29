// Local, deterministic feature discovery: never infer dates from unstructured notices.
export const HINT_STORAGE_KEY = 'better_hrbust_mascot_hints_v1';
export const HINT_COOLDOWN_MS = 24 * 60 * 60 * 1000;
export const HINTS = [
  {
    id: 'appearance-v1', tab: 'dashboard', route: 'settings',
    text: '你知道吗？设置里可以自己换外观哦！',
    action: '去设置'
  },
  {
    id: 'ai-local-move-v1', tab: 'timetable', route: 'ai', requiresReadyAi: true,
    text: '有调课需求？点我打开 AI，确认后才会调整本机课表。',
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
  return HINTS.find(hint =>
    hint.tab === context.tab && !preference.seen.includes(hint.id)
    && (!hint.requiresReadyAi || context.aiReady && context.hasTimetable)
  ) || null;
}

export function recordMascotHint(preference, id, now) {
  if (!ids.has(id)) return preference;
  return { ...preference, lastShownAt: now, seen: [...new Set([...preference.seen, id])] };
}
