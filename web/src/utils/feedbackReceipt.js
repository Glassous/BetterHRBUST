// The feedback server returns RFC3339. Date.parse alone also accepts e.g. "0"
// and rolls an impossible February date into March.
export function hasServerTime(raw) {
  if (typeof raw !== 'string') return false;
  const date = /^(\d{4})-(\d{2})-(\d{2})T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})$/.exec(raw);
  if (!date || !Number.isFinite(Date.parse(raw))) return false;
  const day = new Date(raw.slice(0, 10) + 'T00:00:00Z');
  return Number.isFinite(day.getTime()) && day.toISOString().slice(0, 10) === raw.slice(0, 10);
}
