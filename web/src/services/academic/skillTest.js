/**
 * 等级考试成绩（student/queryscore/skilltestscore.jsdo）
 *
 * 页面是普通表格：表头 + 数据行。按表头定位列，避免列顺序变化。
 */

import { request } from './client.js';

const ENDPOINT = 'student/queryscore/skilltestscore.jsdo';

function cellText(html) {
  return String(html || '')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/\s+/g, ' ')
    .trim();
}

/** 解析第一张带表头的成绩表 */
export function parseSkillTestScores(html) {
  const source = String(html || '').replace(/<!--[\s\S]*?-->/g, '');
  for (const table of source.matchAll(/<table\b[^>]*>([\s\S]*?)<\/table>/gi)) {
    const headers = [...table[1].matchAll(/<th\b[^>]*>([\s\S]*?)<\/th>/gi)]
      .map((m) => cellText(m[1]))
      .filter(Boolean);
    if (headers.length < 2) continue;

    const rows = [...table[1].matchAll(/<tr\b[^>]*>([\s\S]*?)<\/tr>/gi)]
      .map((tr) => [...tr[1].matchAll(/<td\b[^>]*>([\s\S]*?)<\/td>/gi)].map((td) => cellText(td[1])))
      .filter((cells) => cells.length >= 2 && cells.some(Boolean));

    if (rows.length) return { headers, rows };
  }
  return { headers: [], rows: [] };
}

/** 拉取等级考试成绩 */
export async function fetchSkillTestScores() {
  const response = await request(`${ENDPOINT}?_t=${Date.now()}`, {
    encoding: 'gbk',
    headers: { 'Cache-Control': 'no-cache' }
  });
  return parseSkillTestScores(response.html);
}
