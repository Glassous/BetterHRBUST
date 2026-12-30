const key = text => (text || '').normalize('NFKC').trim().toLowerCase();

// A matching article keeps all its attachments. If only a filename matched,
// keep the school article as context, but show only files the student searched for.
export function searchPublicCatalog(items, query, category) {
  const term = key(query);
  return items.flatMap(item => {
    if (category && item.category !== category) return [];
    if (!term || key(item.title).includes(term)) return [item];
    const attachments = item.attachments.filter(file => key(file.title).includes(term));
    return attachments.length ? [{ ...item, attachments }] : [];
  });
}
